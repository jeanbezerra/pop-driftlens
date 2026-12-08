package com.porto.ciops.coa.pop.driftlens.shared.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;

class OpenApiContractTest {
    @Test
    void swaggerDisplaysVersionedPathsAndBuildsServiceUrlsWithoutDuplicatingThePrefix() throws Exception {
        try (var input = new ClassPathResource("openapi.json").getInputStream()) {
            var spec = Json.read(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            String server = spec.get("servers").get(0).get("url").asText();
            assertThat(server).isEqualTo("/pop-driftlens-svc");
            assertThat(spec.get("paths").size()).isPositive();
            for (var path : spec.get("paths").properties()) {
                assertThat(path.getKey()).startsWith("/api/v1/");
                assertThat(server + path.getKey()).doesNotContain("/api/v1/api/v1/");
            }
            assertThat(spec.get("paths").has("/api/v1/auth/me")).isTrue();
            assertThat(server + "/api/v1/auth/me").isEqualTo("/pop-driftlens-svc/api/v1/auth/me");
            assertThat(spec.get("paths").get("/api/v1/openapi").get("get").get("security").size()).isZero();
        }
    }
}
