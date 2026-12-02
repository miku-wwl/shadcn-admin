package com.shadcn.admin.security;

import com.shadcn.admin.common.RequestMetadata;
import com.shadcn.admin.users.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.ExceptionTranslationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityContextRepository securityContexts() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    CsrfTokenRepository csrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    AuthenticationManager authenticationManager(UserRepository users, Passwords passwords) {
        return attempt -> {
            var user = users.findEmail(attempt.getName()).orElse(null);
            String hash = user == null ? null : user.passwordHash();
            boolean matched = passwords.matches((String) attempt.getCredentials(), hash);
            if (!matched || !user.canSignIn()) {
                throw new BadCredentialsException("Invalid email or password.");
            }
            var identity = Identity.from(user);
            return UsernamePasswordAuthenticationToken.authenticated(
                    identity, null, AuthorityUtils.createAuthorityList("ROLE_" + identity.role().name()));
        };
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SecurityContextRepository contexts, CsrfTokenRepository csrf,
                                    ObjectMapper json, UserRepository users,
                                    @Value("${springdoc.api-docs.enabled}") boolean openApi) {
        http.securityContext(context -> context.securityContextRepository(contexts).requireExplicitSave(true))
                .sessionManagement(sessions -> sessions.sessionFixation(fixation -> fixation.changeSessionId()))
                .csrf(config -> config.csrfTokenRepository(csrf))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) ->
                                writeProblem(json, response, HttpStatus.UNAUTHORIZED, "Sign in to continue."))
                        .accessDeniedHandler((request, response, error) ->
                                writeProblem(json, response, HttpStatus.FORBIDDEN, error instanceof CsrfException
                                        ? "Refresh the security token and try again."
                                        : "You do not have permission to perform this action.")))
                .headers(headers -> headers.referrerPolicy(referrer ->
                        referrer.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter
                                .ReferrerPolicy.NO_REFERRER)))
                .addFilterAfter(new VerifySession(users), ExceptionTranslationFilter.class)
                .authorizeHttpRequests(rules -> {
                    rules.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness",
                                    "/actuator/health/readiness", "/api/v1/auth/csrf").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register",
                                    "/api/v1/auth/otp/verify", "/api/v1/auth/otp/resend",
                                    "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password",
                                    "/api/v1/auth/invitations/accept").permitAll();
                    if (openApi) {
                        rules.requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll();
                    }
                    rules.requestMatchers("/api/v1/**").authenticated().anyRequest().denyAll();
                });
        return http.build();
    }

    private static void writeProblem(ObjectMapper json, HttpServletResponse response, HttpStatus status, String detail)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), java.util.Map.of(
                "type", "about:blank", "title", status.getReasonPhrase(), "status", status.value(),
                "detail", detail, "requestId", RequestMetadata.id()));
    }

    private static final class VerifySession extends OncePerRequestFilter {
        private final UserRepository users;

        VerifySession(UserRepository users) {
            this.users = users;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof Identity identity) {
                if (users.findById(identity.id()).filter(identity::isCurrent).isEmpty()) {
                    SessionAccess.clear(request);
                } else {
                    // A tab may still display the previous account after the browser changes cookies.
                    String expected = request.getHeader("X-Expected-Account");
                    if (expected != null && !identity.getName().equals(expected)) {
                        throw new AuthenticationCredentialsNotFoundException("Account changed.");
                    }
                }
            }
            chain.doFilter(request, response);
        }
    }
}
