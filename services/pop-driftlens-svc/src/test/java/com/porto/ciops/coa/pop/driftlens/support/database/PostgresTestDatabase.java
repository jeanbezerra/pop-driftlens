package com.porto.ciops.coa.pop.driftlens.support.database;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class PostgresTestDatabase {
    private static PostgreSQLContainer container;

    private PostgresTestDatabase() {}

    public static synchronized void configure(DynamicPropertyRegistry registry) {
        String url = System.getenv("JDBC_TEST_URL");
        if (url == null) {
            if (container == null) {
                container = new PostgreSQLContainer("postgres:18.6").withDatabaseName("pop_db");
                container.start();
            }
            registry.add("spring.datasource.url", container::getJdbcUrl);
            registry.add("spring.datasource.username", container::getUsername);
            registry.add("spring.datasource.password", container::getPassword);
        } else {
            registry.add("spring.datasource.url", () -> url);
            registry.add("spring.datasource.username", () -> System.getenv("JDBC_TEST_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("JDBC_TEST_PASSWORD"));
        }
    }
}
