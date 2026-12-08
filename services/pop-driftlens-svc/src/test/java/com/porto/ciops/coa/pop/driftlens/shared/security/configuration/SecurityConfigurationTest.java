package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

class SecurityConfigurationTest {
  private final WebApplicationContextRunner runner =
      new WebApplicationContextRunner()
          .withUserConfiguration(SecurityConfiguration.class, Endpoints.class);

  @Test
  void startsWithoutDecoderAndKeepsApiProtected() {
    runner.run(
        context -> {
          var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
          mvc.perform(get("/actuator/health")).andExpect(status().isOk());
          mvc.perform(get("/api/test")).andExpect(status().isUnauthorized());
          mvc.perform(post("/api/test")).andExpect(status().isUnauthorized());
          mvc.perform(get("/api/test").header("Authorization", "Bearer arbitrary-token"))
              .andExpect(status().isUnauthorized());
        });
  }

  @Test
  void configuredDecoderAuthenticatesTokensAndEnforcesRoles() {
    runner
        .withUserConfiguration(TokenConfiguration.class)
        .run(
            context -> {
              var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
              mvc.perform(get("/api/test").header("Authorization", "Bearer invalid"))
                  .andExpect(status().isUnauthorized());
              mvc.perform(get("/api/test").header("Authorization", "Bearer reader"))
                  .andExpect(status().isOk());
              mvc.perform(post("/api/test").header("Authorization", "Bearer reader"))
                  .andExpect(status().isForbidden());
              mvc.perform(post("/api/test").header("Authorization", "Bearer admin"))
                  .andExpect(status().isOk());
              mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer admin"))
                  .andExpect(status().isForbidden());
              mvc.perform(get("/actuator/metrics").header("Authorization", "Bearer admin"))
                  .andExpect(status().isForbidden());
            });
  }

  @Test
  void kubernetesReadDiscoveryAndConnectionUseSeparatePermissions() {
    runner
        .withUserConfiguration(TokenConfiguration.class)
        .run(
            context -> {
              var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
              mvc.perform(
                      get("/api/v1/kubernetes/analyses").header("Authorization", "Bearer reader"))
                  .andExpect(status().isOk());
              mvc.perform(
                      post("/api/v1/kubernetes/analyses").header("Authorization", "Bearer reader"))
                  .andExpect(status().isForbidden());
              mvc.perform(
                      post("/api/v1/kubernetes/analyses")
                          .header("Authorization", "Bearer operator"))
                  .andExpect(status().isOk());
              mvc.perform(
                      put("/api/v1/kubernetes/environments/env/connection")
                          .header("Authorization", "Bearer operator"))
                  .andExpect(status().isForbidden());
              mvc.perform(
                      put("/api/v1/kubernetes/environments/env/connection")
                          .header("Authorization", "Bearer admin"))
                  .andExpect(status().isOk());
            });
  }

  @Test
  void credentialMetadataAndWritesRequireEnvironmentManagement() {
    runner
        .withUserConfiguration(TokenConfiguration.class)
        .run(
            context -> {
              var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
              mvc.perform(get("/api/v1/credentials").header("Authorization", "Bearer reader"))
                  .andExpect(status().isForbidden());
              mvc.perform(get("/api/v1/credentials").header("Authorization", "Bearer operator"))
                  .andExpect(status().isForbidden());
              mvc.perform(post("/api/v1/credentials").header("Authorization", "Bearer operator"))
                  .andExpect(status().isForbidden());
              mvc.perform(get("/api/v1/credentials").header("Authorization", "Bearer admin"))
                  .andExpect(status().isOk());
              mvc.perform(post("/api/v1/credentials").header("Authorization", "Bearer admin"))
                  .andExpect(status().isOk());
            });
  }

  @Configuration(proxyBeanMethods = false)
  @EnableWebSecurity
  @EnableWebMvc
  static class Endpoints {
    @Bean
    ConnectionController connectionController() {
      return new ConnectionController();
    }

    @Bean
    TestController testController() {
      return new TestController();
    }
  }

  @RestController
  static class TestController {
    @GetMapping({
      "/actuator/health",
      "/api/test",
      "/api/v1/kubernetes/analyses",
      "/api/v1/credentials"
    })
    String read() {
      return "ok";
    }

    @PostMapping({"/api/test", "/api/v1/kubernetes/analyses", "/api/v1/credentials"})
    String write() {
      return "ok";
    }
  }

  @RestController
  static class ConnectionController {
    @PutMapping("/api/v1/kubernetes/environments/{id}/connection")
    String configure() {
      return "ok";
    }
  }

  @Configuration(proxyBeanMethods = false)
  static class TokenConfiguration {
    @Bean
    JwtDecoder jwtDecoder() {
      return token -> {
        if (!token.equals("reader") && !token.equals("admin") && !token.equals("operator")) {
          throw new BadJwtException("Invalid test token");
        }
        return Jwt.withTokenValue(token)
            .header("alg", "RS256")
            .subject("test-user")
            .claim(
                "roles",
                List.of(
                    token.equals("admin")
                        ? "ADMIN"
                        : token.equals("operator") ? "OPERATOR" : "READER"))
            .build();
      };
    }
  }
}
