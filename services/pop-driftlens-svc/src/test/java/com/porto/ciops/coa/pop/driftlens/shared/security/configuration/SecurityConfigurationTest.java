package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;

class SecurityConfigurationTest {
    private final WebApplicationContextRunner runner =
            new WebApplicationContextRunner()
                    .withUserConfiguration(SecurityConfiguration.class, Endpoints.class);

    @Test
    void startsWithoutDecoderAndKeepsApiProtected() {
        runner.run(context -> {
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
        runner.withUserConfiguration(TokenConfiguration.class).run(context -> {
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

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    static class Endpoints {
        @Bean
        TestController testController() {
            return new TestController();
        }
    }

    @RestController
    static class TestController {
        @GetMapping({"/actuator/health", "/api/test"})
        String read() {
            return "ok";
        }

        @PostMapping("/api/test")
        String write() {
            return "ok";
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TokenConfiguration {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                if (!token.equals("reader") && !token.equals("admin")) {
                    throw new BadJwtException("Invalid test token");
                }
                return Jwt.withTokenValue(token)
                        .header("alg", "RS256")
                        .subject("test-user")
                        .claim("roles", List.of(token.equals("admin") ? "ADMIN" : "READER"))
                        .build();
            };
        }
    }
}
