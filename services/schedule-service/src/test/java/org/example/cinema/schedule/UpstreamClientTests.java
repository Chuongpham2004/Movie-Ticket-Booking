package org.example.cinema.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.example.cinema.web.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class UpstreamClientTests {

  record Item(String name) {}

  private final AtomicInteger calls = new AtomicInteger();
  private volatile int failuresLeft;
  private volatile int normalStatus = 200;
  private HttpServer server;
  private UpstreamClient client;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          calls.incrementAndGet();
          int status = failuresLeft-- > 0 ? 500 : normalStatus;
          byte[] body = "{\"name\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    client = new UpstreamClient("test-service", url, RestClient.builder());
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void retriesABriefFailure() {
    failuresLeft = 2;
    assertThat(get()).contains(new Item("ok"));
    assertThat(calls).hasValue(3);
  }

  @Test
  void doesNotRetryWhenTheResourceIsMissing() {
    normalStatus = 404;
    assertThat(get()).isEmpty();
    assertThat(calls).hasValue(1);
  }

  @Test
  void stopsCallingAServiceThatKeepsFailing() {
    failuresLeft = Integer.MAX_VALUE;
    for (int i = 0; i < 6; i++) {
      assertUnavailable();
    }
    // Ten failed attempts open the circuit; later requests fail without touching the network.
    assertThat(calls).hasValue(10);
  }

  private void assertUnavailable() {
    assertThatExceptionOfType(ApiException.class)
        .isThrownBy(this::get)
        .satisfies(ex -> assertThat(ex.code()).isEqualTo("UPSTREAM_UNAVAILABLE"));
  }

  private Optional<Item> get() {
    return client.get("/items/{id}", UUID.randomUUID(), Item.class);
  }
}
