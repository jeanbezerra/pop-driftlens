package com.porto.ciops.coa.pop.driftlens.provider.dynatrace.kubernetes;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.porto.ciops.coa.pop.driftlens.collection.exception.CollectionCancelledException;
import com.porto.ciops.coa.pop.driftlens.provider.authentication.SecretResolver;
import com.porto.ciops.coa.pop.driftlens.provider.security.DestinationPolicy;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

class DynatracePlatformClientTest {
  final HttpClient http = mock(HttpClient.class);
  final DestinationPolicy policy = mock(DestinationPolicy.class);
  final SecretResolver secrets = mock(SecretResolver.class);
  final PlatformConnection connection =
      new PlatformConnection("https://env.apps.dynatrace.com", "env:PLATFORM");
  final Instant start = Instant.parse("2026-12-01T00:00:00Z");
  final DynatracePlatformClient client = new DynatracePlatformClient(policy, secrets, http, .1);

  @BeforeEach
  void configure() {
    when(policy.validate(connection.url())).thenReturn(URI.create(connection.url()));
    when(secrets.resolve(
            connection.tenantId(), connection.secretRef(), "DYNATRACE", "PLATFORM_TOKEN"))
        .thenReturn("sensitive-platform-value");
  }

  @SuppressWarnings("unchecked")
  HttpResponse<InputStream> response(int status, String body) {
    var r = (HttpResponse<InputStream>) mock(HttpResponse.class);
    doReturn(status).when(r).statusCode();
    doReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8))).when(r).body();
    return r;
  }

  @SafeVarargs
  final void stub(HttpResponse<InputStream>... responses) throws Exception {
    when(http.send(
            any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
        .thenReturn(responses[0], Arrays.copyOfRange(responses, 1, responses.length));
  }

  @Test
  void treatsWarningsAsPartialAndUsesBearerWithoutReturningTheCredential() throws Exception {
    stub(
        response(
            200,
            """
            {"state":"SUCCEEDED","result":{"records":[],"types":[],"metadata":{"grail":{"scannedBytes":1024,"notifications":[{"severity":"WARN"}]}}}}
            """));
    var result =
        client.query(
            connection,
            "fetch events",
            start,
            start.plusSeconds(600),
            new PlatformQueryBudget(),
            () -> {});
    assertThat(result.partial()).isTrue();
    assertThat(result.scannedBytes()).isEqualTo(1024);
    var requests = ArgumentCaptor.forClass(HttpRequest.class);
    verify(http)
        .send(requests.capture(), ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
    assertThat(requests.getValue().headers().firstValue("Authorization"))
        .contains("Bearer sensitive-platform-value");
  }

  @Test
  void unavailableCredentialIsReportedWithoutCallingTheProviderOrExposingItsError()
      throws Exception {
    when(secrets.resolve(
            connection.tenantId(), connection.secretRef(), "DYNATRACE", "PLATFORM_TOKEN"))
        .thenThrow(new IllegalStateException("sensitive-internal-detail"));
    assertThatThrownBy(
            () ->
                client.query(
                    connection,
                    "fetch events",
                    start,
                    start.plusSeconds(600),
                    new PlatformQueryBudget(),
                    () -> {}))
        .isInstanceOf(PlatformQueryException.class)
        .hasMessage("PLATFORM_SECRET_UNAVAILABLE");
    verifyNoInteractions(http);
  }

  @Test
  void pollsTheOriginalQueryAndCancelsWithTheSameTokenRatherThanExecutingAgain() throws Exception {
    stub(
        response(202, "{\"state\":\"RUNNING\",\"requestToken\":\"token +/\"}"),
        response(
            200,
            "{\"state\":\"SUCCEEDED\",\"result\":{\"records\":[],\"types\":[],\"metadata\":{}}}"),
        response(200, "{}"));
    client.query(
        connection,
        "fetch events",
        start,
        start.plusSeconds(600),
        new PlatformQueryBudget(),
        () -> {});
    var requests = ArgumentCaptor.forClass(HttpRequest.class);
    verify(http, times(3))
        .send(requests.capture(), ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
    assertThat(requests.getAllValues())
        .extracting(r -> r.uri().getPath())
        .containsExactly(
            "/platform/storage/query/v1/query:execute",
            "/platform/storage/query/v1/query:poll",
            "/platform/storage/query/v1/query:cancel");
    assertThat(requests.getAllValues().get(1).uri().getRawQuery()).contains("token+%2B%2F");
  }

  @Test
  void aProviderErrorNeverEchoesTheRawBodyOrSecretAndIsNotRetried() throws Exception {
    stub(response(403, "sensitive-provider-body"));
    assertThatThrownBy(
            () ->
                client.query(
                    connection,
                    "fetch events",
                    start,
                    start.plusSeconds(600),
                    new PlatformQueryBudget(),
                    () -> {}))
        .isInstanceOf(PlatformQueryException.class)
        .hasMessage("PLATFORM_HTTP_403");
    verify(http)
        .send(
            any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
  }

  @Test
  void cancellationStopsBeforePollingAndCancelsTheRemoteQuery() throws Exception {
    stub(response(202, "{\"state\":\"RUNNING\",\"requestToken\":\"token\"}"), response(200, "{}"));
    var checks = new AtomicInteger();
    assertThatThrownBy(
            () ->
                client.query(
                    connection,
                    "fetch events",
                    start,
                    start.plusSeconds(600),
                    new PlatformQueryBudget(),
                    () -> {
                      if (checks.incrementAndGet() > 1) throw new CollectionCancelledException();
                    }))
        .isInstanceOf(CollectionCancelledException.class);
    verify(http, times(2))
        .send(
            any(HttpRequest.class), ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
  }

  @Test
  void boundsTheTotalNumberOfExecutions() {
    var budget = new PlatformQueryBudget();
    for (int i = 0; i < 8; i++) budget.reserve();
    assertThatThrownBy(budget::reserve).hasMessage("QUERY_COUNT_BUDGET");
  }
}
