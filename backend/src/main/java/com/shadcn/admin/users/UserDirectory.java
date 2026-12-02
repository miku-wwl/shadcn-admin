package com.shadcn.admin.users;

import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class UserDirectory {
    public static final int LIST_LIMIT = 5000;
    private static final UUID NEW_USER = new UUID(0, 0);
    private final UserRepository users;
    private final JdbcClient jdbc;

    public UserDirectory(UserRepository users, JdbcClient jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    public void lockAdministration() {
        jdbc.sql("SELECT pg_advisory_xact_lock(941801)").query((row, n) -> true).single();
    }

    public User visible(UUID id) {
        return users.findById(id).filter(user -> !user.isDeleted())
                .orElseThrow(() -> ApiProblem.missing("User"));
    }

    public User locked(UUID id) {
        return users.lockUser(id).orElseThrow(() -> ApiProblem.missing("User"));
    }

    public User current(Identity identity) {
        return users.findById(identity.id()).filter(identity::isCurrent).orElseThrow(Identity::expired);
    }

    public User lockCurrent(Identity identity) {
        return users.lockUser(identity.id()).filter(identity::isCurrent).orElseThrow(Identity::expired);
    }

    public void checkUnique(String username, String email, UUID except) {
        UUID ignored = except == null ? NEW_USER : except;
        if (users.emailInUse(email, ignored)) {
            throw ApiProblem.conflict("An account already uses that email address.");
        }
        if (users.usernameInUse(username, ignored)) {
            throw ApiProblem.conflict("An account already uses that username.");
        }
    }

    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public static String generatedUsername() {
        return "user-" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
    }
}
