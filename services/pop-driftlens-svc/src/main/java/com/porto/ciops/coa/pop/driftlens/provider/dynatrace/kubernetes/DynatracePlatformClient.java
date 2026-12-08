package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import com.porto.ciops.coa.pop.driftlens.provider.authentication.SecretResolver;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import com.porto.ciops.coa.pop.driftlens.shared.serialization.Json;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

@Component
public class DynatracePlatformClient {
  private final DestinationPolicy destinations;
  private final SecretResolver secrets;
  private final HttpClient http;
  private final double scanLimit;
  private final java.util.concurrent.Semaphore slots = new java.util.concurrent.Semaphore(2);

  @Autowired
  public DynatracePlatformClient(
      DestinationPolicy destinations,
      SecretResolver secrets,
      @Value("${driftlens.kubernetes.scan-limit-gbytes:0.1}") double scanLimit) {
    this(
        destinations,
        secrets,
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build(),
        scanLimit);
  }

  DynatracePlatformClient(
      DestinationPolicy destinations, SecretResolver secrets, HttpClient http, double scanLimit) {
    if (!Double.isFinite(scanLimit) || scanLimit <= 0 || scanLimit > 10)
      throw new IllegalArgumentException("Invalid Kubernetes scan budget");
    this.destinations = destinations;
    this.secrets = secrets;
    this.http = http;
    this.scanLimit = scanLimit;
  }

  public double scanLimitGbytes() {
    return scanLimit;
  }

  public PlatformQueryResult query(
      PlatformConnection c,
      String query,
      Instant from,
      Instant to,
      PlatformQueryBudget budget,
      Runnable heartbeat) {
    if (!slots.tryAcquire()) throw new PlatformQueryException("PLATFORM_BUSY");
    try {
      return execute(c, query, from, to, budget, heartbeat);
    } finally {
      slots.release();
    }
  }

  private PlatformQueryResult execute(
      PlatformConnection c,
      String query,
      Instant from,
      Instant to,
      PlatformQueryBudget budget,
      Runnable heartbeat) {
    budget.reserve();
    heartbeat.run();
    var body = new LinkedHashMap<String, Object>();
    body.put("query", query);
    body.put("defaultTimeframeStart", from.toString());
    body.put("defaultTimeframeEnd", to.toString());
    body.put("timezone", "UTC");
    body.put("defaultScanLimitGbytes", scanLimit);
    body.put("maxResultRecords", 5001);
    body.put("maxResultBytes", 6000000);
    body.put("fetchTimeoutSeconds", 25);
    body.put("requestTimeoutMilliseconds", 1000);
    body.put("pollingPromiseSeconds", 30);
    body.put("enablePreview", false);
    String token = null;
    try {
      JsonNode response = request(c, "query:execute", "POST", Json.write(body), null);
      token = response.path("requestToken").asText("");
      for (int polls = 0; polls < 30; polls++) {
        budget.check();
        heartbeat.run();
        String state = response.path("state").asText("");
        if (state.equals("SUCCEEDED")) return result(response.path("result"));
        if (!Set.of("RUNNING", "NOT_STARTED").contains(state) || token.isBlank())
          throw new PlatformQueryException(
              "QUERY_" + (state.matches("[A-Z_]{1,40}") ? state : "INVALID_CONTRACT"));
        Thread.sleep(300);
        response = request(c, "query:poll", "GET", null, token);
      }
      throw new PlatformQueryException("QUERY_TIMEOUT");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PlatformQueryException("QUERY_INTERRUPTED");
    } finally {
      // Cancellation is bounded and never starts a second query. Also releases a finished result.
      if (token != null && !token.isBlank()) {
        try {
          request(c, "query:cancel", "POST", "{}", token);
        } catch (RuntimeException ignored) {
        }
      }
    }
  }

  private PlatformQueryResult result(JsonNode result) {
    if (!result.path("records").isArray() || !result.path("types").isArray())
      throw new PlatformQueryException("QUERY_INVALID_CONTRACT");
    var notifications = result.path("metadata").path("grail").path("notifications");
    boolean partial = false;
    for (var n : notifications)
      if (!n.path("severity").asText("").equalsIgnoreCase("INFO")) partial = true;
    if (result.path("metadata").path("notifications").size() > 0) partial = true;
    long scanned = result.path("metadata").path("grail").path("scannedBytes").asLong(-1);
    return new PlatformQueryResult(result.path("records"), partial, scanned);
  }

  private JsonNode request(
      PlatformConnection c, String operation, String method, String body, String token) {
    URI origin = destinations.validate(c.url());
    String query =
        token == null
            ? ""
            : "?request-token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8)
                + (operation.equals("query:poll") ? "&request-timeout-milliseconds=1000" : "");
    URI uri = URI.create(origin + "/platform/storage/query/v1/" + operation + query);
    String secret;
    try {
      secret = secrets.resolve(c.tenantId(), c.secretRef(), "DYNATRACE", "PLATFORM_TOKEN").trim();
    } catch (RuntimeException unavailable) {
      throw new PlatformQueryException("PLATFORM_SECRET_UNAVAILABLE");
    }
    if (secret.isBlank() || secret.contains("\n") || secret.contains("\r"))
      throw new PlatformQueryException("PLATFORM_SECRET_UNAVAILABLE");
    var builder =
        HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(12))
            .header("Authorization", "Bearer " + secret)
            .header("Accept", "application/json");
    if (method.equals("POST"))
      builder
          .header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(body));
    else builder.GET();
    try {
      var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
      try (var input = response.body()) {
        int status = response.statusCode();
        if (status != 200 && status != 202)
          throw new PlatformQueryException("PLATFORM_HTTP_" + status);
        byte[] bytes = input.readNBytes(6500001);
        if (bytes.length > 6500000) throw new PlatformQueryException("QUERY_RESPONSE_TOO_LARGE");
        try {
          return Json.read(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException invalid) {
          throw new PlatformQueryException("QUERY_INVALID_JSON");
        }
      }
    } catch (IOException e) {
      throw new PlatformQueryException("PLATFORM_UNAVAILABLE");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new PlatformQueryException("QUERY_INTERRUPTED");
    }
  }
}
