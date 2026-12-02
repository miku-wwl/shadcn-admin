package com.shadcn.admin.auth;

import com.shadcn.admin.audit.AuditLog;
import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.config.AdminProperties;
import com.shadcn.admin.notifications.AccountMail;
import com.shadcn.admin.security.Passwords;
import com.shadcn.admin.security.SessionAccess;
import com.shadcn.admin.users.Role;
import com.shadcn.admin.users.User;
import com.shadcn.admin.users.UserDirectory;
import com.shadcn.admin.users.UserRepository;
import com.shadcn.admin.users.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.shadcn.admin.auth.ChallengeStore.Purpose.reset_password;
import static com.shadcn.admin.auth.ChallengeStore.Purpose.verify_email;

@Service
public class AccountChallenges {
    private static final Duration RESEND_DELAY = Duration.ofMinutes(1);
    private final UserRepository users;
    private final UserDirectory directory;
    private final ChallengeStore store;
    private final TokenDigests tokens;
    private final Passwords passwords;
    private final AccountMail mail;
    private final AdminProperties config;
    private final Clock clock;
    private final SessionAccess sessions;
    private final AuditLog audit;

    AccountChallenges(UserRepository users, UserDirectory directory, ChallengeStore store, TokenDigests tokens,
                      Passwords passwords, AccountMail mail, AdminProperties config, Clock clock,
                      SessionAccess sessions, AuditLog audit) {
        this.users = users;
        this.directory = directory;
        this.store = store;
        this.tokens = tokens;
        this.passwords = passwords;
        this.mail = mail;
        this.config = config;
        this.clock = clock;
        this.sessions = sessions;
        this.audit = audit;
    }

    @Transactional
    public void register(String email, String password) {
        if (!config.registrationEnabled()) {
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN, "Public registration is disabled.");
        }
        String hash = passwords.hash(password);
        directory.lockAdministration();
        if (users.findEmail(email).isPresent()) {
            return;
        }
        Instant now = clock.instant();
        User user = new User("New", "member", UserDirectory.generatedUsername(), email, "", hash,
                UserStatus.invited, Role.cashier, now);
        user.requireVerification();
        users.saveAndFlush(user);
        sendVerification(user, now);
    }

    @Transactional
    public void resend(String email) {
        var now = clock.instant();
        lockByEmail(email).filter(AccountChallenges::canVerify).ifPresent(user -> sendVerification(user, now));
    }

    @Transactional
    public boolean verify(String email, String code) {
        var account = lockByEmail(email).filter(AccountChallenges::canVerify);
        if (account.isEmpty()) {
            return false;
        }
        User user = account.get();
        Instant now = clock.instant();
        var challenge = store.latest(user.id(), verify_email).filter(value -> value.usable(now));
        if (challenge.isEmpty()) {
            return false;
        }
        if (!tokens.matches(challenge.get().digest(), "otp:" + user.id(), code)) {
            store.fail(user.id(), verify_email);
            return false;
        }
        user.markVerified(now);
        user.changeAccess(user.role(), UserStatus.active, now);
        store.consume(user.id(), verify_email, now);
        audit.record(user.id(), "auth.email-verified", "user", user.id(), "success");
        return true;
    }

    @Transactional
    public void forgot(String email) {
        Instant now = clock.instant();
        lockByEmail(email).filter(user -> user.canSignIn() && user.isVerified()).ifPresent(user -> {
            if (!maySend(store.latest(user.id(), reset_password), now)) {
                return;
            }
            String token = tokens.token();
            store.issue(user.id(), reset_password, tokens.protect("reset", token), now, now.plus(Duration.ofMinutes(30)));
            mail.queue(user.email(), "Reset your Shadcn Admin password",
                    "Set a new password within 30 minutes:\n" + config.link("/reset-password", token));
        });
    }

    @Transactional
    public boolean reset(String token, String password) {
        String digest = tokens.protect("reset", token);
        var account = store.resetUser(digest).flatMap(users::lockUser)
                .filter(user -> user.canSignIn() && user.isVerified());
        if (account.isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        User user = account.get();
        if (store.latest(user.id(), reset_password).filter(value -> value.usable(now))
                .filter(value -> tokens.matches(value.digest(), "reset", token)).isEmpty()) {
            return false;
        }
        user.changePassword(passwords.hash(password), now);
        store.consume(user.id(), reset_password, now);
        sessions.revoke(user.id().toString());
        audit.record(user.id(), "auth.password-reset", "user", user.id(), "success");
        return true;
    }

    public void issueInvitation(User user, String note) {
        Instant now = clock.instant();
        if (!maySend(store.invitation(user.id()), now)) {
            throw new ApiProblem(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "Wait a minute before sending this invitation again.");
        }
        String token = tokens.token();
        store.invite(user.id(), tokens.protect("invite", token), now, now.plus(Duration.ofHours(48)));
        String message = "You have been invited to Shadcn Admin as " + user.role().name() + "."
                + (note == null || note.isBlank() ? "" : "\n\n" + note.strip())
                + "\n\nActivate your account within 48 hours:\n" + config.link("/accept-invitation", token);
        mail.queue(user.email(), "Your Shadcn Admin invitation", message);
    }

    @Transactional
    public boolean accept(String token, String password) {
        String digest = tokens.protect("invite", token);
        var account = store.invitedUser(digest).flatMap(users::lockUser)
                .filter(user -> user.status() == UserStatus.invited && !user.isDemo());
        if (account.isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        User user = account.get();
        if (store.invitation(user.id()).filter(value -> value.usable(now))
                .filter(value -> tokens.matches(value.digest(), "invite", token)).isEmpty()) {
            return false;
        }
        user.changePassword(passwords.hash(password), now);
        user.markVerified(now);
        user.changeAccess(user.role(), UserStatus.active, now);
        store.accept(user.id(), now);
        audit.record(user.id(), "auth.invitation-accepted", "user", user.id(), "success");
        return true;
    }

    public void revoke(UUID user) {
        store.clear(user);
    }

    private Optional<User> lockByEmail(String email) {
        return users.findEmailId(email).flatMap(users::lockUser)
                .filter(user -> user.email().equalsIgnoreCase(email));
    }

    private void sendVerification(User user, Instant now) {
        if (maySend(store.latest(user.id(), verify_email), now)) {
            String code = tokens.code();
            store.issue(user.id(), verify_email, tokens.protect("otp:" + user.id(), code),
                    now, now.plus(Duration.ofMinutes(10)));
            mail.queue(user.email(), "Verify your Shadcn Admin email",
                    "Your verification code is " + code + ". It expires in 10 minutes.");
        }
    }

    private static boolean canVerify(User user) {
        return !user.isVerified() && !user.isDemo() && user.passwordHash() != null
                && (user.status() == UserStatus.invited || user.status() == UserStatus.active);
    }

    private static boolean maySend(Optional<ChallengeStore.Challenge> existing, Instant now) {
        return existing.isEmpty() || !now.isBefore(existing.get().issuedAt().plus(RESEND_DELAY));
    }
}
