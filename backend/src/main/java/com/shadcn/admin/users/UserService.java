package com.shadcn.admin.users;

import com.shadcn.admin.audit.AuditLog;
import com.shadcn.admin.auth.AccountChallenges;
import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.security.Passwords;
import com.shadcn.admin.security.SessionAccess;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class UserService {
    private final UserRepository users;
    private final UserDirectory directory;
    private final AccountChallenges challenges;
    private final Passwords passwords;
    private final SessionAccess sessions;
    private final AuditLog audit;
    private final JdbcClient jdbc;
    private final Clock clock;

    UserService(UserRepository users, UserDirectory directory, AccountChallenges challenges, Passwords passwords,
                SessionAccess sessions, AuditLog audit, JdbcClient jdbc, Clock clock) {
        this.users = users;
        this.directory = directory;
        this.challenges = challenges;
        this.passwords = passwords;
        this.sessions = sessions;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<UserView> list() {
        var page = users.directory(PageRequest.of(0, UserDirectory.LIST_LIMIT + 1));
        if (page.size() > UserDirectory.LIST_LIMIT) {
            throw ApiProblem.conflict("The user directory exceeds the 5,000-row list limit.");
        }
        return page.stream().map(UserView::from).toList();
    }

    @Transactional(readOnly = true)
    public UserView get(UUID id) {
        return UserView.from(directory.visible(id));
    }

    @Transactional
    public UserView create(Identity actor, UserCommands.Create command) {
        lockAndRevalidate(actor);
        requireScope(actor, command.role());
        var status = command.status() == null ? UserStatus.active : command.status();
        if (status == UserStatus.invited) {
            throw ApiProblem.invalid("status", "Use the invitation workflow for invited accounts.");
        }
        var email = UserDirectory.normalizeEmail(command.email());
        var username = text(command.username(), null, 2, "username");
        directory.checkUnique(username, email, null);
        var user = users.saveAndFlush(new User(command.firstName().strip(), command.lastName().strip(), username, email,
                command.phoneNumber().strip(), passwords.hash(command.password()), status, command.role(), clock.instant()));
        audit.success(actor, "user.create", "user", user.id());
        return UserView.from(user);
    }

    @Transactional
    public UserView update(Identity actor, UUID id, UserCommands.Patch command) {
        lockAndRevalidate(actor);
        var user = managed(actor, id);
        var role = command.role() == null ? user.role() : command.role();
        requireScope(actor, role);
        var status = command.status() == null ? user.status() : command.status();
        checkTransition(user, status);
        var username = text(command.username(), user.username(), 2, "username");
        if (command.email() != null && command.email().isBlank()) {
            throw ApiProblem.invalid("email", "Enter a valid email address.");
        }
        var email = command.email() == null ? user.email() : UserDirectory.normalizeEmail(command.email());
        directory.checkUnique(username, email, id);
        var now = clock.instant();
        long before = user.authVersion();
        Role previousRole = user.role();
        UserStatus previousStatus = user.status();
        user.changeIdentity(text(command.firstName(), user.firstName(), 1, "firstName"),
                text(command.lastName(), user.lastName(), 1, "lastName"), username, email,
                command.phoneNumber() == null ? user.phoneNumber() : command.phoneNumber().strip(), now);
        if (command.password() != null && !command.password().isBlank()) {
            if (user.isDemo() || user.status() == UserStatus.invited) {
                throw ApiProblem.invalid("password", "This account cannot be assigned a password here.");
            }
            user.changePassword(passwords.hash(command.password()), now);
            audit.success(actor, "user.password-change", "user", id);
        }
        user.changeAccess(role, status, now);
        revokeIfChanged(user, before);
        protectAdministrator();
        audit.success(actor, "user.update", "user", id);
        if (previousRole != role) {
            audit.success(actor, "user.role-change", "user", id);
        }
        if (previousStatus != status) {
            audit.success(actor, "user.status-change", "user", id);
        }
        return UserView.from(user);
    }

    @Transactional
    public void delete(Identity actor, UUID id, String confirmation) {
        lockAndRevalidate(actor);
        var user = managed(actor, id);
        if (actor.id().equals(id)) {
            throw ApiProblem.forbidden();
        }
        if (!user.username().equals(confirmation.strip())) {
            throw ApiProblem.invalid("confirmation", "Enter the current username to confirm deletion.");
        }
        erase(actor, user);
        protectAdministrator();
    }

    @Transactional
    public UserView invite(Identity actor, UserCommands.Invite command) {
        lockAndRevalidate(actor);
        requireScope(actor, command.role());
        String email = UserDirectory.normalizeEmail(command.email());
        User user = users.findEmailId(email).map(id -> managed(actor, id)).orElse(null);
        if (user == null) {
            user = new User("Invited", "member", UserDirectory.generatedUsername(), email, "",
                    null, UserStatus.invited, command.role(), clock.instant());
            user.requireVerification();
            users.saveAndFlush(user);
        } else {
            checkInvitation(user);
            user.changeAccess(command.role(), UserStatus.invited, clock.instant());
        }
        challenges.issueInvitation(user, command.message());
        audit.success(actor, "user.invite", "user", user.id());
        return UserView.from(user);
    }

    @Transactional
    public void bulkStatus(Identity actor, UserCommands.BulkStatus command) {
        var targets = select(actor, command.ids());
        for (User user : targets) {
            checkTransition(user, command.status());
            if (user.status() != command.status()) {
                long before = user.authVersion();
                user.changeAccess(user.role(), command.status(), clock.instant());
                revokeIfChanged(user, before);
                audit.success(actor, "user.status-change", "user", user.id());
            }
        }
        protectAdministrator();
        audit.success(actor, "user.bulk-status", "user", null);
    }

    @Transactional
    public void bulkDelete(Identity actor, UserCommands.BulkDelete command) {
        if (!"DELETE".equals(command.confirmation().strip())) {
            throw ApiProblem.invalid("confirmation", "Type DELETE to confirm.");
        }
        select(actor, command.ids()).forEach(user -> erase(actor, user));
        protectAdministrator();
        audit.success(actor, "user.bulk-delete", "user", null);
    }

    @Transactional
    public void bulkInvite(Identity actor, UserCommands.BulkInvite command) {
        for (User user : select(actor, command.ids())) {
            checkInvitation(user);
            user.changeAccess(user.role(), UserStatus.invited, clock.instant());
            challenges.issueInvitation(user, command.message());
            audit.success(actor, "user.invite", "user", user.id());
        }
        audit.success(actor, "user.bulk-invite", "user", null);
    }

    private List<User> select(Identity actor, List<UUID> ids) {
        if (new HashSet<>(ids).size() != ids.size()) {
            throw ApiProblem.invalid("ids", "Select each user once.");
        }
        lockAndRevalidate(actor);
        return ids.stream().sorted().map(id -> managed(actor, id)).toList();
    }

    private void lockAndRevalidate(Identity actor) {
        directory.lockAdministration();
        if (!actor.isCurrent(directory.locked(actor.id()))) {
            throw Identity.expired();
        }
    }

    private User managed(Identity actor, UUID id) {
        var user = directory.locked(id);
        requireScope(actor, user.role());
        return user;
    }

    private static void requireScope(Identity actor, Role role) {
        if (!actor.role().canManage(role)) {
            throw ApiProblem.forbidden();
        }
    }

    private static void checkTransition(User user, UserStatus next) {
        if (user.status() != next && next == UserStatus.invited) {
            throw ApiProblem.invalid("status", "Use the invitation workflow for invited accounts.");
        }
        if (user.status() != next && next == UserStatus.active
                && !user.isDemo() && (user.status() == UserStatus.invited || user.passwordHash() == null
                    || user.needsVerification())) {
            throw ApiProblem.conflict("The account must complete onboarding before activation.");
        }
    }

    private static void checkInvitation(User user) {
        if (user.isDemo() || user.passwordHash() != null
                || (user.status() != UserStatus.invited && user.status() != UserStatus.inactive)) {
            throw ApiProblem.conflict("Only pending accounts without a password can receive an invitation.");
        }
    }

    private void erase(Identity actor, User user) {
        if (actor.id().equals(user.id())) {
            throw ApiProblem.forbidden();
        }
        long before = user.authVersion();
        user.erase(clock.instant());
        revokeIfChanged(user, before);
        jdbc.sql("DELETE FROM user_settings WHERE user_id = :id").param("id", user.id()).update();
        jdbc.sql("DELETE FROM user_integrations WHERE user_id = :id").param("id", user.id()).update();
        audit.success(actor, "user.delete", "user", user.id());
    }

    private void revokeIfChanged(User user, long before) {
        if (user.authVersion() != before) {
            challenges.revoke(user.id());
            sessions.revoke(user.id().toString());
        }
    }

    private void protectAdministrator() {
        if (users.activeAdministratorCount() == 0) {
            throw ApiProblem.conflict("At least one active superadmin with sign-in access is required.");
        }
    }

    static String text(String value, String existing, int min, String field) {
        if (value == null) {
            return existing;
        }
        String trimmed = value.strip();
        if (trimmed.length() < min || trimmed.codePoints().anyMatch(Character::isISOControl)) {
            throw ApiProblem.invalid(field, "Enter a valid value with at least " + min + " character(s).");
        }
        return trimmed;
    }
}
