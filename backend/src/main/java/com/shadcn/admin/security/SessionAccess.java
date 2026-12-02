package com.shadcn.admin.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;

@Component
public class SessionAccess {
    private final SecurityContextRepository contexts;
    private final CsrfTokenRepository csrf;
    private final JdbcClient jdbc;
    private final ChangeSessionIdAuthenticationStrategy fixation = new ChangeSessionIdAuthenticationStrategy();

    public SessionAccess(SecurityContextRepository contexts, CsrfTokenRepository csrf, JdbcClient jdbc) {
        this.contexts = contexts;
        this.csrf = csrf;
        this.jdbc = jdbc;
    }

    public void open(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        fixation.onAuthentication(authentication, request, response);
        csrf.saveToken(null, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        request.getSession().setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME,
                authentication.getName());
    }

    public static void clear(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    public void revoke(Identity identity) {
        revoke(identity.getName());
    }

    public void revoke(String principal) {
        jdbc.sql("DELETE FROM spring_session WHERE principal_name = :principal")
                .param("principal", principal).update();
    }
}
