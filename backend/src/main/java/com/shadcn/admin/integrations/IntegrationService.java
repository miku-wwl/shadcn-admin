package com.shadcn.admin.integrations;

import com.shadcn.admin.audit.AuditLog;
import com.shadcn.admin.common.ApiProblem;
import com.shadcn.admin.security.Identity;
import com.shadcn.admin.users.UserDirectory;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IntegrationService {
    private static final String CATALOG = """
            SELECT i.id, i.name, i.description, coalesce(ui.enabled, false) AS enabled
            FROM integrations i LEFT JOIN user_integrations ui ON i.id = ui.integration_id AND ui.user_id = :user
            """;
    private final JdbcClient jdbc;
    private final AuditLog audit;
    private final UserDirectory users;

    IntegrationService(JdbcClient jdbc, AuditLog audit, UserDirectory users) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<Integration> list(Identity actor) {
        return jdbc.sql(CATALOG + " ORDER BY i.name").param("user", actor.id()).query(Integration.class).list();
    }

    @Transactional
    public Integration update(Identity actor, String id, boolean enabled) {
        var user = users.locked(actor.id());
        if (!actor.isCurrent(user)) {
            throw Identity.expired();
        }
        int changed = jdbc.sql("""
                INSERT INTO user_integrations(user_id, integration_id, enabled)
                SELECT :user, id, :enabled FROM integrations WHERE id = :id
                ON CONFLICT (user_id, integration_id) DO UPDATE SET enabled = excluded.enabled, updated_at = now()
                """).param("user", actor.id()).param("id", id).param("enabled", enabled).update();
        if (changed == 0) {
            throw ApiProblem.missing("Integration");
        }
        audit.success(actor, enabled ? "integration.enable" : "integration.disable", "integration", id);
        return jdbc.sql(CATALOG + " WHERE i.id = :id").param("user", actor.id()).param("id", id)
                .query(Integration.class).single();
    }

    record Integration(String id, String name, String description, boolean enabled) {
        public String getConnectionStatus() {
            return "not_configured";
        }
    }
}
