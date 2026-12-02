package com.shadcn.admin.config;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ActiveProfiles("demo")
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class DemoDataTest {
    private static final String PASSWORD = UUID.randomUUID() + "z7";

    @Container
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17.12-bookworm");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
        registry.add("admin.bootstrap-email", () -> "demo-test@example.invalid");
        registry.add("admin.bootstrap-password", () -> PASSWORD);
        registry.add("admin.token-secret", UUID.randomUUID()::toString);
    }

    @Autowired JdbcClient jdbc;
    @Autowired DemoData demo;
    @Autowired InitialAdministrator administrator;

    @Test
    void seedIsBoundedAndDoesNotRestoreDeletedDataOrRotateCredentials() throws Exception {
        assertThat(count("SELECT count(*) FROM users WHERE demo AND password_hash IS NULL")).isEqualTo(500);
        assertThat(count("SELECT count(*) FROM tasks WHERE demo")).isEqualTo(100);
        assertThat(count("SELECT count(*) FROM messages")).isEqualTo(12);
        assertThat(count("SELECT count(DISTINCT date_trunc('month', sold_at)) FROM sales_transactions WHERE demo")).isEqualTo(12);
        assertThat(count("SELECT count(*) FROM integrations")).isEqualTo(15);
        var before = jdbc.sql("SELECT password_hash FROM users WHERE role = 'superadmin'").query(String.class).single();
        jdbc.sql("DELETE FROM tasks WHERE id = 'TASK-1001'").update();
        var args = new DefaultApplicationArguments();
        administrator.run(args);
        demo.run(args);
        assertThat(count("SELECT count(*) FROM tasks WHERE demo")).isEqualTo(99);
        assertThat(jdbc.sql("SELECT password_hash FROM users WHERE role = 'superadmin'").query(String.class).single())
                .isEqualTo(before);
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO conversation_members VALUES (:cid, :uid)")
                .param("cid", UUID.randomUUID()).param("uid", UUID.randomUUID()).update())
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO tasks(id,title,status,label,priority) VALUES ('TASK-1','Invalid','broken','feature','low')
                """).update()).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    private long count(String sql) {
        return jdbc.sql(sql).query(Long.class).single();
    }
}
