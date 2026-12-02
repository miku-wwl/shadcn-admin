package com.shadcn.admin.auth;

import com.shadcn.admin.common.ApiProblem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class RateLimits {
    private final JdbcClient jdbc;
    private final TokenDigests tokens;

    RateLimits(JdbcClient jdbc, TokenDigests tokens) {
        this.jdbc = jdbc;
        this.tokens = tokens;
    }

    void check(String action, String remoteAddress, String account, int perIp, int perAccount) {
        int ipAttempts = add(action, "ip", remoteAddress);
        if (ipAttempts > perIp || (account != null && add(action, "account", account) > perAccount)) {
            throw new ApiProblem(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again in a minute.");
        }
    }

    private int add(String action, String group, String identifier) {
        return jdbc.sql("""
                INSERT INTO auth_rate_limits (bucket, attempts, expires_at)
                VALUES (:bucket, 1, now() + interval '1 minute')
                ON CONFLICT (bucket) DO UPDATE SET
                    attempts = CASE WHEN auth_rate_limits.expires_at <= now() THEN 1
                        ELSE least(auth_rate_limits.attempts + 1, 10000) END,
                    expires_at = CASE WHEN auth_rate_limits.expires_at <= now() THEN excluded.expires_at
                        ELSE auth_rate_limits.expires_at END
                RETURNING attempts
                """).param("bucket", tokens.protect("limit:" + action + ":" + group, identifier))
                .query(Integer.class).single();
    }

    @Scheduled(fixedDelayString = "PT5M")
    void prune() {
        jdbc.sql("DELETE FROM auth_rate_limits WHERE expires_at < now()").update();
    }
}
