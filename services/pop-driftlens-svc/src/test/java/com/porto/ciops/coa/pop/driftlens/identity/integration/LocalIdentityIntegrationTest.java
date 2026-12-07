package com.porto.ciops.coa.pop.driftlens.identity.integration;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.nio.file.*;
import java.time.Instant;
import java.util.*;

@SpringBootTest(properties={"spring.quartz.auto-startup=false", "driftlens.auth.mode=local",
        "driftlens.auth.directory=target/security-integration-tests", "logging.level.root=WARN"})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LocalIdentityIntegrationTest {
    private static final String PASSWORD = "Integration-Only-Password-783!";
    @Autowired WebApplicationContext web;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtEncoder encoder;
    @MockitoBean DestinationPolicy destinations;
    private MockMvc mvc;
    private String adminToken;
    private UUID tenant;
    private UUID adminId;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        String authUrl = System.getenv("JDBC_AUTH_TEST_URL");
        if (authUrl == null) {
            PostgresTestDatabase.configure(registry);
        } else {
            registry.add("spring.datasource.url", () -> authUrl);
            registry.add("spring.datasource.username", () -> System.getenv("JDBC_TEST_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("JDBC_TEST_PASSWORD"));
        }
    }

    @BeforeAll
    void setupCreatesTheFirstAdminOnlyWithTheLocalSecret() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(web).apply(springSecurity()).build();
        String setupToken = Files.readString(Path.of("target/security-integration-tests/setup-token")).strip();
        mvc.perform(post("/api/v1/auth/setup").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("setupToken", "incorrect", "tenantName", "Integration",
                        "username", "admin", "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
        String setup = json(Map.of("setupToken", setupToken, "tenantName", "Integration",
                "username", "admin", "password", PASSWORD));
        var result = mvc.perform(post("/api/v1/auth/setup").contentType(MediaType.APPLICATION_JSON).content(setup))
                .andExpect(status().isCreated()).andReturn();
        var body = read(result);
        adminToken = body.get("accessToken").asText();
        tenant = UUID.fromString(body.get("tenantId").asText());
        adminId = UUID.fromString(read(mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk()).andReturn()).get("id").asText());
        String stored = jdbc.sql("SELECT password_hash FROM pop_driftlens_svc.auth_user WHERE id=:id")
                .param("id", adminId).query(String.class).single();
        assertThat(stored).isNotEqualTo(PASSWORD);
        assertThat(passwords.matches(PASSWORD, stored)).isTrue();
        mvc.perform(post("/api/v1/auth/setup").contentType(MediaType.APPLICATION_JSON).content(setup))
                .andExpect(status().isConflict());
    }

    @Test
    void rolesEnforceReadOperateAndAdministerPermissions() throws Exception {
        String reader = createAndLogin("reader", "READER");
        String operator = createAndLogin("operator", "OPERATOR");
        mvc.perform(get("/api/v1/providers").header("Authorization", bearer(reader))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/users").header("Authorization", bearer(reader))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/collections").header("Authorization", bearer(reader))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/collections").header("Authorization", bearer(operator))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/auth/users").header("Authorization", bearer(operator))).andExpect(status().isForbidden());
        String users = mvc.perform(get("/api/v1/auth/users").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(users).doesNotContain("passwordHash", "password_hash", PASSWORD);
        mvc.perform(get("/api/v1/auth/roles").header("Authorization", bearer(adminToken))).andExpect(status().isOk());
    }

    @Test
    void adminCanCreateEnvironmentsAndGrantsCannotCrossTenants() throws Exception {
        UUID environment = UUID.randomUUID();
        mvc.perform(post("/api/v1/environments").header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("id", environment,
                        "tenantName", "Integration", "name", "env-" + environment,
                        "baseUrl", "https://example.live.dynatrace.com", "secretRef", "env:TEST_TOKEN"))))
                .andExpect(status().isCreated());
        String username = "scoped-" + UUID.randomUUID();
        var created = createUser(username, "READER", Set.of(environment));
        String token = login(username, PASSWORD);
        var environments = read(mvc.perform(get("/api/v1/environments").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn());
        assertThat(environments.size()).isEqualTo(1);
        assertThat(environments.get(0).get("id").asText()).isEqualTo(environment.toString());

        UUID otherTenant = UUID.randomUUID(), foreignEnvironment = UUID.randomUUID(), foreignUser = UUID.randomUUID();
        jdbc.sql("INSERT INTO pop_driftlens_svc.tenant(id,name) VALUES (:id,'Other tenant')")
                .param("id", otherTenant).update();
        jdbc.sql("INSERT INTO pop_driftlens_svc.provider_environment(id,tenant_id,provider_id,name,base_url,secret_ref)"
                + " VALUES (:id,:tenant,'DYNATRACE','foreign','https://example.live.dynatrace.com','env:TEST_TOKEN')")
                .param("id", foreignEnvironment).param("tenant", otherTenant).update();
        jdbc.sql("INSERT INTO pop_driftlens_svc.auth_user(id,tenant_id,username,password_hash)"
                + " VALUES (:id,:tenant,'foreign',:hash)").param("id", foreignUser).param("tenant", otherTenant)
                .param("hash", passwords.encode(PASSWORD)).update();
        mvc.perform(put("/api/v1/auth/users/" + created.get("id").asText())
                .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", true, "roles", Set.of("READER"), "environments", Set.of(foreignEnvironment)))))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/auth/users/" + foreignUser).header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", false, "roles", Set.of("READER"), "environments", Set.of()))))
                .andExpect(status().isNotFound());
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO pop_driftlens_svc.auth_user_environment(tenant_id,user_id,environment_id)"
                + " VALUES (:tenant,:id,:env)").param("tenant", tenant)
                .param("id", UUID.fromString(created.get("id").asText())).param("env", foreignEnvironment).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void accessChangesRevokeTokensAndLastAdministratorIsPreserved() throws Exception {
        String username = "revoked-" + UUID.randomUUID();
        var created = createUser(username, "READER", Set.of());
        String token = login(username, PASSWORD);
        mvc.perform(put("/api/v1/auth/users/" + created.get("id").asText())
                .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", false, "roles", Set.of("READER"), "environments", Set.of()))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/auth/users/" + adminId).header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("enabled", true, "roles", Set.of("READER"), "environments", Set.of()))))
                .andExpect(status().isConflict());
    }

    @Test
    void passwordChangeAndLogoutInvalidatePreviouslyIssuedTokens() throws Exception {
        String username = "password-" + UUID.randomUUID();
        createUser(username, "READER", Set.of());
        String token = login(username, PASSWORD);
        String newPassword = "Replacement-Password-739!";
        mvc.perform(put("/api/v1/auth/password").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", PASSWORD, "newPassword", newPassword))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        requestLogin(username, PASSWORD).andExpect(status().isUnauthorized());
        String replacement = login(username, newPassword);
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(replacement)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(replacement))).andExpect(status().isUnauthorized());
    }

    @Test
    void incorrectPasswordsPersistFailuresAndTemporarilyLockAccount() throws Exception {
        String username = "locked-" + UUID.randomUUID();
        var created = createUser(username, "READER", Set.of());
        for (int i = 0; i < 5; i++) requestLogin(username, "Incorrect-password!").andExpect(status().isUnauthorized());
        assertThat(jdbc.sql("SELECT failed_attempts FROM pop_driftlens_svc.auth_user WHERE id=:id")
                .param("id", UUID.fromString(created.get("id").asText())).query(Integer.class).single()).isEqualTo(5);
        requestLogin(username, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void permissionsAreReadFromTheDatabaseForEveryRequest() throws Exception {
        String reader = createAndLogin("permissions", "READER");
        jdbc.sql("DELETE FROM pop_driftlens_svc.auth_role_permission"
                + " WHERE role_code='READER' AND permission_code='API_READ'").update();
        try {
            mvc.perform(get("/api/v1/providers").header("Authorization", bearer(reader)))
                    .andExpect(status().isForbidden());
        } finally {
            jdbc.sql("INSERT INTO pop_driftlens_svc.auth_role_permission(role_code,permission_code)"
                    + " VALUES ('READER','API_READ')").update();
        }
        mvc.perform(get("/api/v1/providers").header("Authorization", bearer(reader)))
                .andExpect(status().isOk());
    }

    @Test
    void signatureIssuerAudienceAndExpirationAreValidated() throws Exception {
        for (var claims : List.of(
                claims("urn:wrong", "driftlens", Instant.now().plusSeconds(60)),
                claims("urn:driftlens", "wrong-audience", Instant.now().plusSeconds(60)),
                claims("urn:driftlens", "driftlens", Instant.now().minusSeconds(120)))) {
            String token = encoder.encode(JwtEncoderParameters.from(
                    JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
            mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
        }
        String[] parts = adminToken.split("\\.");
        String signature = (parts[2].startsWith("a") ? "b" : "a") + parts[2].substring(1);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(parts[0] + "." + parts[1] + "." + signature)))
                .andExpect(status().isUnauthorized());
    }

    private JwtClaimsSet claims(String issuer, String audience, Instant expiration) {
        return JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(adminId.toString())
                .issuedAt(Instant.now().minusSeconds(300)).expiresAt(expiration)
                .claim("tenant_id", tenant.toString()).claim("token_version", 0).build();
    }

    private String createAndLogin(String prefix, String role) throws Exception {
        String username = prefix + "-" + UUID.randomUUID();
        createUser(username, role, Set.of());
        return login(username, PASSWORD);
    }

    private JsonNode createUser(String username, String role, Set<UUID> environments) throws Exception {
        return read(mvc.perform(post("/api/v1/auth/users").header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("username", username,
                        "password", PASSWORD, "roles", Set.of(role), "environments", environments))))
                .andExpect(status().isCreated()).andReturn());
    }

    private ResultActions requestLogin(String username, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("tenantId", tenant, "username", username, "password", password))));
    }

    private String login(String username, String password) throws Exception {
        return read(requestLogin(username, password).andExpect(status().isOk()).andReturn()).get("accessToken").asText();
    }

    private static String json(Object value) { return Json.MAPPER.writeValueAsString(value); }
    private static JsonNode read(MvcResult result) throws Exception { return Json.read(result.getResponse().getContentAsString()); }
    private static String bearer(String token) { return "Bearer " + token; }
}
