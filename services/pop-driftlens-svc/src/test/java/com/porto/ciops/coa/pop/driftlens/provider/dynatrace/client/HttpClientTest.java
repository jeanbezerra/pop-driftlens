package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import com.sun.net.httpserver.HttpServer;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;

import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

class HttpClientTest {

    @Test
    void respects429RetryAfterAndDoesNotRetryAuthorizationFailures() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        server.createContext(
                "/api/v2/entities",
                exchange -> {
                    assertThat(exchange.getRequestHeaders().getFirst("Authorization"))
                            .isEqualTo("Api-Token unit-test-only");
                    int count = calls.incrementAndGet();
                    exchange.getResponseHeaders().set("Retry-After", "0");
                    byte[] response = "{\"entities\":[]}".getBytes();
                    exchange.sendResponseHeaders(count == 1 ? 429 : 200, response.length);
                    exchange.getResponseBody().write(response);
                    exchange.close();
                });
        server.createContext(
                "/api/v2/activeGates",
                exchange -> {
                    calls.incrementAndGet();
                    exchange.sendResponseHeaders(403, -1);
                    exchange.close();
                });
        server.start();
        try {
            var destinations = mock(DestinationPolicy.class);
            when(destinations.validate(anyString()))
                    .thenReturn(URI.create("http://127.0.0.1:" + server.getAddress().getPort()));
            var client =
                    new DynatraceClient(
                            destinations, ref -> "unit-test-only", new SimpleMeterRegistry());
            var c =
                    new CollectionContext(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "test",
                            "env:TEST",
                            Json.read("{}"));
            assertThat(client.get(c, "/api/v2/entities", Map.of()).path("entities").isArray())
                    .isTrue();
            assertThat(calls.get()).isEqualTo(2);
            assertThatThrownBy(() -> client.get(c, "/api/v2/activeGates", Map.of()))
                    .hasMessage("PROVIDER_AUTHORIZATION");
            assertThat(calls.get()).isEqualTo(3);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void retryAfterSupportsHttpDateAndSsrfPolicyRejectsUntrustedTargets() {
        Instant now = Instant.parse("2026-12-03T00:00:00Z");
        assertThat(DynatraceClient.retryDelay("Thu, 03 Dec 2026 00:01:00 GMT", 0, now))
                .isEqualTo(Duration.ofMinutes(1));
        var policy = new DestinationPolicy("127.0.0.1,localhost");
        for (String url :
                List.of(
                        "https://127.0.0.1",
                        "https://localhost",
                        "http://localhost",
                        "https://unapproved.example",
                        "https://user@localhost",
                        "https://localhost/api"))
            assertThatThrownBy(() -> policy.validate(url))
                    .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void providerUnavailableUsesBoundedRetries() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        server.createContext(
                "/api/v2/entities",
                exchange -> {
                    calls.incrementAndGet();
                    exchange.getResponseHeaders().set("Retry-After", "0");
                    exchange.sendResponseHeaders(503, -1);
                    exchange.close();
                });
        server.start();
        try {
            var destinations = mock(DestinationPolicy.class);
            when(destinations.validate(anyString()))
                    .thenReturn(URI.create("http://127.0.0.1:" + server.getAddress().getPort()));
            var client =
                    new DynatraceClient(
                            destinations, ref -> "unit-test-only", new SimpleMeterRegistry());
            var c =
                    new CollectionContext(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "test",
                            "env:TEST",
                            Json.read("{}"));
            assertThatThrownBy(() -> client.get(c, "/api/v2/entities", Map.of()))
                    .hasMessage("PROVIDER_HTTP_503");
            assertThat(calls.get()).isEqualTo(4);
        } finally {
            server.stop(0);
        }
    }
}
