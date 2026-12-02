package com.shadcn.admin.audit;

import com.shadcn.admin.common.RequestMetadata;
import com.shadcn.admin.common.SqlTime;
import com.shadcn.admin.security.Identity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class AuditLog {
    private final JdbcClient jdbc;

    public AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void success(Identity actor, String action, String targetType, Object targetId) {
        record(actor == null ? null : actor.id(), action, targetType, targetId, "success");
    }

    public void record(UUID actor, String action, String targetType, Object targetId, String outcome) {
        jdbc.sql("""
                INSERT INTO audit_logs (actor_id, action, target_type, target_id, outcome, request_id)
                VALUES (:actor, :action, :type, :target, :outcome, :request)
                """)
                .param("actor", actor).param("action", action).param("type", targetType)
                .param("target", targetId == null ? null : targetId.toString())
                .param("outcome", outcome).param("request", RequestMetadata.id()).update();
    }

    public List<Entry> list(long before, int limit) {
        return jdbc.sql("SELECT * FROM audit_logs WHERE id < :before ORDER BY id DESC LIMIT :limit")
                .param("before", before).param("limit", limit)
                .query((row, n) -> new Entry(row.getLong("id"), row.getObject("actor_id", UUID.class),
                        row.getString("action"), row.getString("target_type"), row.getString("target_id"),
                        SqlTime.read(row, "occurred_at"), row.getString("outcome"),
                        row.getObject("request_id", UUID.class))).list();
    }

    public record Entry(long id, UUID actorId, String action, String targetType, String targetId,
                        Instant timestamp, String outcome, UUID requestId) {}
}
