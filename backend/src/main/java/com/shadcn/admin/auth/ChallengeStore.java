package com.shadcn.admin.auth;

import com.shadcn.admin.common.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChallengeStore {
    enum Purpose { verify_email, reset_password }

    private final JdbcClient jdbc;

    ChallengeStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Challenge> latest(UUID user, Purpose purpose) {
        return jdbc.sql("SELECT * FROM auth_challenges WHERE user_id = :user AND purpose = :purpose")
                .param("user", user).param("purpose", purpose.name()).query(ChallengeStore::challenge).optional();
    }

    Optional<UUID> resetUser(String digest) {
        return jdbc.sql("SELECT user_id FROM auth_challenges WHERE purpose = 'reset_password' AND token_digest = :digest")
                .param("digest", digest).query(UUID.class).optional();
    }

    void issue(UUID user, Purpose purpose, String digest, Instant now, Instant expires) {
        jdbc.sql("""
                INSERT INTO auth_challenges (user_id, purpose, token_digest, issued_at, expires_at)
                VALUES (:user, :purpose, :digest, :now, :expires)
                ON CONFLICT (user_id, purpose) DO UPDATE SET token_digest = excluded.token_digest,
                    issued_at = excluded.issued_at, expires_at = excluded.expires_at,
                    attempts = 0, consumed_at = null
                """).param("user", user).param("purpose", purpose.name()).param("digest", digest)
                .param("now", SqlTime.utc(now)).param("expires", SqlTime.utc(expires)).update();
    }

    void fail(UUID user, Purpose purpose) {
        jdbc.sql("UPDATE auth_challenges SET attempts = attempts + 1 WHERE user_id = :user AND purpose = :purpose")
                .param("user", user).param("purpose", purpose.name()).update();
    }

    void consume(UUID user, Purpose purpose, Instant now) {
        jdbc.sql("UPDATE auth_challenges SET consumed_at = :now WHERE user_id = :user AND purpose = :purpose")
                .param("user", user).param("purpose", purpose.name()).param("now", SqlTime.utc(now)).update();
    }

    Optional<Challenge> invitation(UUID user) {
        return jdbc.sql("SELECT *, 0 AS attempts FROM invitations WHERE user_id = :user")
                .param("user", user).query(ChallengeStore::challenge).optional();
    }

    Optional<UUID> invitedUser(String digest) {
        return jdbc.sql("SELECT user_id FROM invitations WHERE token_digest = :digest")
                .param("digest", digest).query(UUID.class).optional();
    }

    void invite(UUID user, String digest, Instant now, Instant expires) {
        jdbc.sql("""
                INSERT INTO invitations (user_id, token_digest, issued_at, expires_at)
                VALUES (:user, :digest, :now, :expires)
                ON CONFLICT (user_id) DO UPDATE SET token_digest = excluded.token_digest,
                    issued_at = excluded.issued_at, expires_at = excluded.expires_at, consumed_at = null
                """).param("user", user).param("digest", digest).param("now", SqlTime.utc(now))
                .param("expires", SqlTime.utc(expires)).update();
    }

    void accept(UUID user, Instant now) {
        jdbc.sql("UPDATE invitations SET consumed_at = :now WHERE user_id = :user")
                .param("user", user).param("now", SqlTime.utc(now)).update();
    }

    void clear(UUID user) {
        jdbc.sql("DELETE FROM auth_challenges WHERE user_id = :user").param("user", user).update();
        jdbc.sql("DELETE FROM invitations WHERE user_id = :user").param("user", user).update();
    }

    private static Challenge challenge(ResultSet row, int n) throws SQLException {
        return new Challenge(row.getString("token_digest"), SqlTime.read(row, "issued_at"),
                SqlTime.read(row, "expires_at"), SqlTime.read(row, "consumed_at"), row.getInt("attempts"));
    }

    record Challenge(String digest, Instant issuedAt, Instant expiresAt, Instant consumedAt, int attempts) {
        boolean usable(Instant now) {
            return consumedAt == null && now.isBefore(expiresAt) && attempts < 5;
        }
    }
}
