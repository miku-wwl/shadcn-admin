package com.shadcn.admin.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("demo")
@Order(20)
class DemoData implements ApplicationRunner {
    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final Environment environment;

    DemoData(JdbcClient jdbc, JdbcTemplate template, Environment environment) {
        this.jdbc = jdbc;
        this.template = template;
        this.environment = environment;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (environment.matchesProfiles("production")) {
            throw new IllegalStateException("Choose either the production or demo Spring profile.");
        }
        if (jdbc.sql("INSERT INTO installation_flags(name) VALUES ('demo-v1') ON CONFLICT DO NOTHING").update() == 1) {
            template.execute((ConnectionCallback<Void>) connection -> {
                ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/demo/seed.sql"));
                return null;
            });
        }
    }
}
