package com.porto.ciops.coa.pop.driftlens.shared.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.URI;
import java.net.http.*;
import java.util.HashSet;
import java.util.Set;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"spring.quartz.auto-startup=false", "logging.level.root=WARN", "driftlens.auth.mode=local"})
@Import(TestAuthenticationConfiguration.class)
class DocumentationIntegrationTest {
    @Value("${local.server.port}") int port;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) { PostgresTestDatabase.configure(registry); }

    @Test
    void contextHomeLoadsSwaggerAndItsLocalAssetsWithoutAuthentication() throws Exception {
        var home = get("/");
        assertThat(home.statusCode()).isEqualTo(200);
        assertThat(home.body()).contains("Swagger UI", "swagger-ui-bundle.js", "swagger-initializer.js");
        assertThat(get("/webjars/swagger-ui/5.36.0/swagger-ui.css").statusCode()).isEqualTo(200);
        assertThat(get("/webjars/swagger-ui/5.36.0/swagger-ui-bundle.js").statusCode()).isEqualTo(200);
        assertThat(get("/swagger-initializer.js").body()).contains("./api/v1/openapi", "validatorUrl: null");
        var redirect = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/pop-driftlens-svc"))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("location").orElseThrow()).endsWith("/pop-driftlens-svc/");
    }

    @Test
    void specificationUsesTheContextAndBusinessEndpointsStayProtected() throws Exception {
        var response = get("/api/v1/openapi");
        assertThat(response.statusCode()).isEqualTo(200);
        var spec = Json.read(response.body());
        assertThat(spec.get("servers").get(0).get("url").asText()).isEqualTo("/pop-driftlens-svc");
        assertThat(spec.get("paths").get("/api/v1/openapi").get("get").get("security").size()).isZero();
        for (String path : new String[] {"/actuator/health", "/actuator/health/readiness", "/actuator/health/liveness"}) {
            var health = get(path);
            assertThat(health.statusCode()).as(path).isEqualTo(200);
            assertThat(Json.read(health.body()).get("status").asText()).as(path).isEqualTo("UP");
        }
        assertThat(get("/api/v1/providers").statusCode()).isEqualTo(401);
    }

    @Test
    void requestBodyLimitStillAppliesInsideTheContext() throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/v1/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(" ".repeat(1_048_577))).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("X-Correlation-ID")).isPresent();
    }

    @Test
    void everyApiRouteIsVersionedDocumentedAndCategorized() throws Exception {
        var spec = Json.read(get("/api/v1/openapi").body());
        assertThat(spec.get("info").get("version").asText()).matches("1\\.\\d+\\.\\d+");
        Set<String> categories = new HashSet<>();
        for (var tag : spec.get("tags")) {
            assertThat(tag.get("description").asText()).isNotBlank();
            assertThat(categories.add(tag.get("name").asText())).isTrue();
        }
        assertThat(categories).isNotEmpty();

        Set<String> documented = new HashSet<>();
        Set<String> operationIds = new HashSet<>();
        for (var path : spec.get("paths").properties()) {
            for (var operation : path.getValue().properties()) {
                var details = operation.getValue();
                assertThat(details.get("tags").size()).as(path.getKey()).isEqualTo(1);
                assertThat(categories).contains(details.get("tags").get(0).asText());
                assertThat(operationIds.add(details.get("operationId").asText())).isTrue();
                documented.add(operation.getKey().toUpperCase(java.util.Locale.ROOT)
                        + " " + path.getKey());
            }
        }

        Set<String> registered = new HashSet<>();
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("com.porto.ciops.coa.pop.driftlens")) return;
            for (String path : mapping.getPatternValues()) {
                assertThat(path).startsWith("/api/v1/");
                for (var method : mapping.getMethodsCondition().getMethods()) {
                    registered.add(method.name() + " " + path);
                }
            }
        });
        assertThat(documented).containsExactlyInAnyOrderElementsOf(registered);
    }

    private URI uri(String path) { return URI.create("http://localhost:" + port + "/pop-driftlens-svc" + path); }
    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
