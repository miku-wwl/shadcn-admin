package com.shadcn.admin.chats;

import com.shadcn.admin.common.SqlTime;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ChatRepository {
    private final JdbcClient jdbc;

    ChatRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Contact> contacts(UUID actor, int limit) {
        return jdbc.sql("""
                SELECT id, concat_ws(' ', first_name, last_name) AS name, username
                FROM users WHERE id <> :actor AND deleted_at IS NULL AND status = 'active'
                ORDER BY username, id LIMIT :limit
                """).param("actor", actor).param("limit", limit).query(Contact.class).list();
    }

    long countContacts(List<UUID> ids) {
        return jdbc.sql("SELECT count(*) FROM users WHERE id IN (:ids) AND deleted_at IS NULL AND status = 'active'")
                .param("ids", ids).query(Long.class).single();
    }

    List<Conversation> list(UUID actor, int limit) {
        return jdbc.sql(conversationsSql() + " ORDER BY c.updated_at DESC, c.id LIMIT :limit")
                .param("actor", actor).param("limit", limit).query(ChatRepository::conversation).list();
    }

    Conversation get(UUID actor, UUID id) {
        return jdbc.sql(conversationsSql() + " AND c.id = :id")
                .param("actor", actor).param("id", id).query(ChatRepository::conversation).single();
    }

    private static String conversationsSql() {
        return """
                SELECT c.id, c.updated_at, people.title, people.subtitle,
                       last_message.id AS message_id, last_message.sender_id, last_message.content,
                       last_message.created_at, concat_ws(' ', sender.first_name, sender.last_name) AS sender_name
                FROM conversation_members mine JOIN conversations c ON c.id = mine.conversation_id
                JOIN LATERAL (
                    SELECT string_agg(concat_ws(' ', u.first_name, u.last_name), ', ' ORDER BY u.username) AS title,
                           CASE WHEN count(*) = 1 THEN max(u.username)
                                ELSE (count(*) + 1)::text || ' members' END AS subtitle
                    FROM conversation_members m JOIN users u ON u.id = m.user_id
                    WHERE m.conversation_id = c.id AND m.user_id <> :actor
                ) people ON true
                LEFT JOIN LATERAL (
                    SELECT id, sender_id, content, created_at FROM messages
                    WHERE conversation_id = c.id ORDER BY id DESC LIMIT 1
                ) last_message ON true
                LEFT JOIN users sender ON sender.id = last_message.sender_id
                WHERE mine.user_id = :actor
                """;
    }

    Optional<UUID> create(UUID id, String directKey) {
        return jdbc.sql("""
                INSERT INTO conversations(id, direct_key) VALUES (:id, :key)
                ON CONFLICT (direct_key) DO NOTHING RETURNING id
                """).param("id", id).param("key", directKey).query(UUID.class).optional();
    }

    UUID byDirectKey(String directKey) {
        return jdbc.sql("SELECT id FROM conversations WHERE direct_key = :key")
                .param("key", directKey).query(UUID.class).single();
    }

    void addMember(UUID id, UUID user) {
        jdbc.sql("INSERT INTO conversation_members(conversation_id, user_id) VALUES (:id, :user)")
                .param("id", id).param("user", user).update();
    }

    boolean hasMember(UUID id, UUID actor) {
        return jdbc.sql("SELECT EXISTS(SELECT 1 FROM conversation_members WHERE conversation_id = :id AND user_id = :actor)")
                .param("id", id).param("actor", actor).query(Boolean.class).single();
    }

    List<Message> history(UUID id, long before, int limit) {
        return jdbc.sql("""
                SELECT m.id AS message_id, m.sender_id, m.content, m.created_at,
                       concat_ws(' ', u.first_name, u.last_name) AS sender_name
                FROM messages m JOIN users u ON u.id = m.sender_id
                WHERE m.conversation_id = :id AND m.id < :before
                ORDER BY m.id DESC LIMIT :limit
                """).param("id", id).param("before", before).param("limit", limit)
                .query(ChatRepository::message).list();
    }

    Message send(UUID id, UUID actor, String content) {
        jdbc.sql("UPDATE conversations SET updated_at = clock_timestamp() WHERE id = :id")
                .param("id", id).update();
        return jdbc.sql("""
                WITH sent AS (
                    INSERT INTO messages(conversation_id, sender_id, content, created_at)
                    VALUES (:id, :actor, :content, clock_timestamp())
                    RETURNING id, sender_id, content, created_at
                )
                SELECT sent.id AS message_id, sent.sender_id, sent.content, sent.created_at,
                    concat_ws(' ', u.first_name, u.last_name) AS sender_name
                FROM sent JOIN users u ON u.id = sent.sender_id
                """).param("id", id).param("actor", actor).param("content", content)
                .query(ChatRepository::message).single();
    }

    private static Conversation conversation(ResultSet row, int n) throws SQLException {
        return new Conversation(row.getObject("id", UUID.class), row.getString("title"),
                row.getString("subtitle"), SqlTime.read(row, "updated_at"),
                row.getObject("message_id") == null ? null : message(row, n));
    }

    private static Message message(ResultSet row, int n) throws SQLException {
        return new Message(row.getString("message_id"), row.getObject("sender_id", UUID.class),
                row.getString("sender_name"), row.getString("content"), SqlTime.read(row, "created_at"));
    }

    record Contact(UUID id, String name, String username) {}
    record Conversation(UUID id, String title, String subtitle, Instant updatedAt, Message lastMessage) {}
    record Message(String id, UUID senderId, String senderName, String content, Instant createdAt) {}
}
