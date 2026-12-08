package com.porto.ciops.coa.pop.driftlens.support.database;

import org.springframework.test.context.DynamicPropertyRegistry;
/** Explicit connections to dedicated integration-test databases; never the application database. */
public final class PostgresTestDatabase {
    private PostgresTestDatabase() {}

    public static void configure(DynamicPropertyRegistry registry) {
        configure(registry, "JDBC_TEST_URL");
    }

    public static void configureIdentity(DynamicPropertyRegistry registry) {
        configure(registry, "JDBC_AUTH_TEST_URL");
    }

    private static void configure(DynamicPropertyRegistry registry, String urlVariable) {
        String url = required(urlVariable);
        String user = required("JDBC_TEST_USER");
        String password = required("JDBC_TEST_PASSWORD");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> user);
        registry.add("spring.datasource.password", () -> password);
    }

    private static String required(String variable) {
        String value = System.getenv(variable);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Integration tests require " + variable
                    + " for a dedicated PostgreSQL 18 database."
                    + " The default build needs no database; omit -Pintegration-tests.");
        }
        return value;
    }
}
