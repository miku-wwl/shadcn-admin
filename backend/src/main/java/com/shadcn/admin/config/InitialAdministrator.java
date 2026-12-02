package com.shadcn.admin.config;

import com.shadcn.admin.security.Passwords;
import com.shadcn.admin.users.Role;
import com.shadcn.admin.users.User;
import com.shadcn.admin.users.UserDirectory;
import com.shadcn.admin.users.UserRepository;
import com.shadcn.admin.users.UserStatus;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(10)
class InitialAdministrator implements ApplicationRunner {
    private final AdminProperties properties;
    private final UserRepository users;
    private final UserDirectory directory;
    private final Passwords passwords;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final Validator validator;
    private final Environment environment;

    InitialAdministrator(AdminProperties properties, UserRepository users, UserDirectory directory,
                         Passwords passwords, JdbcClient jdbc, Clock clock, Validator validator, Environment environment) {
        this.properties = properties;
        this.users = users;
        this.directory = directory;
        this.passwords = passwords;
        this.jdbc = jdbc;
        this.clock = clock;
        this.validator = validator;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        directory.lockAdministration();
        if (environment.matchesProfiles("production")) {
            if (!"https".equals(properties.publicUrl().getScheme())) {
                throw new IllegalStateException("Set APP_PUBLIC_URL to the HTTPS origin for production.");
            }
            if (environment.matchesProfiles("demo") || jdbc.sql("""
                    SELECT EXISTS(SELECT 1 FROM installation_flags WHERE name = 'demo-v1')
                    """).query(Boolean.class).single()) {
                throw new IllegalStateException("Production requires a separate database without demo seed data.");
            }
        }
        int firstStart = jdbc.sql("INSERT INTO installation_flags(name) VALUES ('administrator') ON CONFLICT DO NOTHING")
                .update();
        if (firstStart == 0 || users.activeAdministratorCount() > 0) {
            return;
        }
        String email = properties.bootstrapEmail();
        String password = properties.bootstrapPassword();
        if (!validator.validate(new Bootstrap(email, password)).isEmpty()
                || password.codePointCount(0, password.length()) < 16) {
            throw new IllegalStateException("Set ADMIN_EMAIL and an ADMIN_PASSWORD of at least 16 characters.");
        }
        if (password.codePoints().distinct().count() < 8) {
            throw new IllegalStateException("Use a stronger ADMIN_PASSWORD with at least eight distinct characters.");
        }
        var now = clock.instant();
        var user = new User("Platform", "Administrator", "platform-admin", UserDirectory.normalizeEmail(email), "",
                passwords.hash(password), UserStatus.active, Role.superadmin, now);
        user.markVerified(now);
        users.saveAndFlush(user);
    }

    private record Bootstrap(@NotBlank @Email @Size(max = 254) String email,
                             @NotBlank @Size(min = 16, max = 72) String password) {}
}
