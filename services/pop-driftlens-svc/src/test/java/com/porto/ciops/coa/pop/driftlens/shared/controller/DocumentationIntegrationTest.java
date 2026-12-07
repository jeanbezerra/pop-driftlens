package com.porto.ciops.coa.pop.driftlens.shared.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.porto.ciops.coa.pop.driftlens.support.configuration.TestAuthenticationConfiguration;
import com.porto.ciops.coa.pop.driftlens.support.database.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"spring.quartz.auto-startup=false", "logging.level.root=WARN"})
@Import(TestAuthenticationConfiguration.class)
class DocumentationIntegrationTest {
    @Value("${local.server.port}") int port;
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
        assertThat(spec.get("servers").get(0).get("url").asText()).isEqualTo("/pop-driftlens-svc/api/v1");
        assertThat(spec.get("paths").get("/openapi").get("get").get("security").size()).isZero();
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

    private URI uri(String path) { return URI.create("http://localhost:" + port + "/pop-driftlens-svc" + path); }
    private HttpResponse<String> get(String path) throws Exception {
        return client.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
