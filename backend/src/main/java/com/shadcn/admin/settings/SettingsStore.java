package com.shadcn.admin.settings;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
class SettingsStore {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    SettingsStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    <T> Optional<T> read(UUID id, String section, Class<T> type) {
        return jdbc.sql("SELECT preferences::text FROM user_settings WHERE user_id = :id AND section = :section")
                .param("id", id).param("section", section).query(String.class).optional()
                .map(value -> json.readValue(value, type));
    }

    void write(UUID id, String section, Object value) {
        jdbc.sql("""
                INSERT INTO user_settings (user_id, section, preferences)
                VALUES (:id, :section, CAST(:preferences AS jsonb))
                ON CONFLICT (user_id, section) DO UPDATE SET preferences = excluded.preferences
                """).param("id", id).param("section", section).param("preferences", json.writeValueAsString(value)).update();
    }
}
