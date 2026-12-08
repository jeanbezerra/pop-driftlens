package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.client;

import com.porto.ciops.coa.pop.driftlens.provider.authentication.SecretResolver;
import com.porto.ciops.coa.pop.driftlens.provider.exception.ProviderException;
import com.porto.ciops.coa.pop.driftlens.provider.model.CollectionContext;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;

import io.github.resilience4j.circuitbreaker.*;
import io.github.resilience4j.ratelimiter.*;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

import java.net.*;
import java.net.http.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class DynatraceClient {

    private final DestinationPolicy destinations;

    private final SecretResolver secrets;

    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    private final Map<UUID, CircuitBreaker> breakers = new ConcurrentHashMap<>();

    private final Map<UUID, RateLimiter> limiters = new ConcurrentHashMap<>();

    public DynatraceClient(DestinationPolicy destinations, SecretResolver secrets) {
        this.destinations = destinations;
        this.secrets = secrets;
    }

    public JsonNode get(CollectionContext context, String path, Map<String, String> query) {
        if (!path.startsWith("/api/v2/") || path.contains("..") || path.contains("?"))
            throw new IllegalArgumentException("Invalid operation");
        URI origin = destinations.validate(context.baseUrl());
        String params =
                query.entrySet().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                        .collect(java.util.stream.Collectors.joining("&"));
        URI uri = URI.create(origin + path + (params.isEmpty() ? "" : "?" + params));
        var breaker =
                breakers.computeIfAbsent(
                        context.environmentId(), id -> CircuitBreaker.ofDefaults(id.toString()));
        var limiter =
                limiters.computeIfAbsent(
                        context.environmentId(),
                        id ->
                                RateLimiter.of(
                                        id.toString(),
                                        RateLimiterConfig.custom()
                                                .limitForPeriod(10)
                                                .limitRefreshPeriod(Duration.ofSeconds(1))
                                                .timeoutDuration(Duration.ofSeconds(5))
                                                .build()));
        return breaker.executeSupplier(
                () -> {
                    for (int attempt = 0; attempt < 4; attempt++) {
                        RateLimiter.waitForPermission(limiter);
                        try {
                            var request =
                                    HttpRequest.newBuilder(uri)
                                            .timeout(Duration.ofSeconds(30))
                                            .header("Accept", "application/json")
                                            .header(
                                                    "Authorization",
                                                    "Api-Token "
                                                            + secrets.resolve(context.tenantId(),context.secretRef(),"DYNATRACE","API_TOKEN"))
                                            .GET();
                            var response =
                                    http.send(
                                            request.build(),
                                            HttpResponse.BodyHandlers.ofInputStream());
                            int status = response.statusCode();
                            try (var body = response.body()) {
                                if (status == 200) {
                                    byte[] bytes = body.readNBytes(10_485_761);
                                    if (bytes.length > 10_485_760)
                                        throw new ProviderException("PAYLOAD_TOO_LARGE");
                                    return Json.MAPPER.readTree(bytes);
                                }
                                if (status == 401 || status == 403)
                                    throw new ProviderException("PROVIDER_AUTHORIZATION");
                                if (status != 429 && status < 500 || attempt == 3)
                                    throw new ProviderException("PROVIDER_HTTP_" + status);
                            }
                            Duration delay =
                                    retryDelay(
                                            response.headers()
                                                    .firstValue("Retry-After")
                                                    .orElse(null),
                                            attempt,
                                            Instant.now());
                            // Long Retry-After is surfaced to the durable queue instead of tying up
                            // a worker indefinitely.
                            if (delay.compareTo(Duration.ofSeconds(30)) > 0)
                                throw new ProviderException("PROVIDER_RETRY_AFTER");
                            Thread.sleep(delay.toMillis());
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new ProviderException("INTERRUPTED");
                        } catch (java.io.IOException e) {
                            if (attempt == 3) throw new ProviderException("PROVIDER_IO");
                            try {
                                Thread.sleep(250L << attempt);
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                throw new ProviderException("INTERRUPTED");
                            }
                        }
                    }
                    throw new ProviderException("PROVIDER_UNAVAILABLE");
                });
    }

    public static Duration retryDelay(String header, int attempt, Instant now) {
        if (header != null) {
            try {
                return Duration.ofSeconds(Math.max(0, Long.parseLong(header)));
            } catch (NumberFormatException ignored) {
                try {
                    return Duration.between(
                                            now,
                                            ZonedDateTime.parse(
                                                            header,
                                                            DateTimeFormatter.RFC_1123_DATE_TIME)
                                                    .toInstant())
                                    .isNegative()
                            ? Duration.ZERO
                            : Duration.between(
                                    now,
                                    ZonedDateTime.parse(
                                                    header, DateTimeFormatter.RFC_1123_DATE_TIME)
                                            .toInstant());
                } catch (java.time.format.DateTimeParseException malformed) {
                    /* use bounded backoff */
                }
            }
        }
        return Duration.ofMillis((500L << attempt) + ThreadLocalRandom.current().nextLong(250));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
