package com.shadcn.admin.auth;

import com.shadcn.admin.audit.AuditLog;
import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.security.SessionAccess;
import com.shadcn.admin.users.UserDirectory;
import com.shadcn.admin.users.UserView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    private final AuthenticationManager authentication;
    private final SessionAccess sessions;
    private final UserDirectory users;
    private final AccountChallenges challenges;
    private final RateLimits rate;
    private final AuditLog audit;

    AuthController(AuthenticationManager authentication, SessionAccess sessions, UserDirectory users,
                   AccountChallenges challenges, RateLimits rate, AuditLog audit) {
        this.authentication = authentication;
        this.sessions = sessions;
        this.users = users;
        this.challenges = challenges;
        this.rate = rate;
        this.audit = audit;
    }

    @GetMapping("/csrf")
    Csrf csrf(CsrfToken token) {
        return new Csrf(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/login")
    UserView login(@RequestBody @Valid Credentials input, HttpServletRequest request, HttpServletResponse response) {
        String email = UserDirectory.normalizeEmail(input.email());
        rate.check("login", request.getRemoteAddr(), email, 50, 12);
        try {
            var authenticated = authentication.authenticate(UsernamePasswordAuthenticationToken
                    .unauthenticated(email, input.password()));
            Identity identity = (Identity) authenticated.getPrincipal();
            var user = users.current(identity);
            audit.success(identity, "auth.login", "user", identity.id());
            sessions.open(authenticated, request, response);
            return UserView.from(user);
        } catch (AuthenticationException failure) {
            audit.record(null, "auth.login", "user", null, "failure");
            throw new ApiProblem(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }
    }

    @GetMapping("/me")
    UserView me(@AuthenticationPrincipal Identity identity) {
        return UserView.from(users.current(identity));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@AuthenticationPrincipal Identity identity, HttpServletRequest request) {
        SessionAccess.clear(request);
        audit.success(identity, "auth.logout", "user", identity.id());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@RequestBody @Valid Credentials input, HttpServletRequest request) {
        var email = UserDirectory.normalizeEmail(input.email());
        rate.check("register", request.getRemoteAddr(), email, 12, 3);
        challenges.register(email, input.password());
    }

    @PostMapping("/otp/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resend(@RequestBody @Valid Address input, HttpServletRequest request) {
        var email = UserDirectory.normalizeEmail(input.email());
        rate.check("otp-resend", request.getRemoteAddr(), email, 15, 3);
        challenges.resend(email);
    }

    @PostMapping("/otp/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verify(@RequestBody @Valid Verification input, HttpServletRequest request) {
        var email = UserDirectory.normalizeEmail(input.email());
        rate.check("otp-verify", request.getRemoteAddr(), email, 30, 8);
        if (!challenges.verify(email, input.otp())) {
            throw ApiProblem.invalid("otp", "The verification code is invalid or expired.");
        }
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forgot(@RequestBody @Valid Address input, HttpServletRequest request) {
        var email = UserDirectory.normalizeEmail(input.email());
        rate.check("forgot", request.getRemoteAddr(), email, 15, 3);
        challenges.forgot(email);
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody @Valid TokenPassword input, HttpServletRequest request) {
        rate.check("reset", request.getRemoteAddr(), null, 20, 0);
        if (!challenges.reset(input.token(), input.password())) {
            throw ApiProblem.invalid("token", "The reset link is invalid or expired.");
        }
    }

    @PostMapping("/invitations/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@RequestBody @Valid TokenPassword input, HttpServletRequest request) {
        rate.check("accept", request.getRemoteAddr(), null, 20, 0);
        if (!challenges.accept(input.token(), input.password())) {
            throw ApiProblem.invalid("token", "The invitation link is invalid or expired.");
        }
    }

    record Csrf(String headerName, String token) {}
    record Address(@NotBlank @Email @Size(max = 254) String email) {}
    record Credentials(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    record Verification(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Pattern(regexp = "[0-9]{6}") String otp) {}
    record TokenPassword(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
                         @NotBlank @Size(max = 72) String password) {}
}
