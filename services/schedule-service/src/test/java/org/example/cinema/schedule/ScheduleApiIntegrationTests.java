package org.example.cinema.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.example.cinema.messaging.EventContracts;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.MessagingContainers;
import org.example.cinema.web.CorrelationId;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Tag("integration")
@SpringBootTest(properties = "cinema.outbox.poll-interval=100ms")
@AutoConfigureMockMvc
class ScheduleApiIntegrationTests {

  private static final UUID MOVIE = UUID.randomUUID();
  private static final UUID ENDED_MOVIE = UUID.randomUUID();
  private static final UUID ROOM = UUID.randomUUID();
  private static final UUID CINEMA = UUID.randomUUID();
  private static final String PRICES = "{\"STANDARD\":90000,\"VIP\":120000}";

  private static volatile String lastCorrelationId;
  private static final HttpServer upstream = startUpstream();

  @TestConfiguration
  @Import(MessagingContainers.class)
  static class Configuration {
    @Bean
    Declarables bookingQueue() {
      return EventTopology.queue("test.booking", ShowtimeCreated.TYPE, ShowtimeCancelled.TYPE);
    }
  }

  @DynamicPropertySource
  static void upstreamUrls(DynamicPropertyRegistry registry) {
    String url = "http://127.0.0.1:" + upstream.getAddress().getPort();
    registry.add("schedule.movie-service-url", () -> url);
    registry.add("schedule.cinema-service-url", () -> url);
  }

  @AfterAll
  static void stopUpstream() {
    upstream.stop(0);
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired RabbitTemplate rabbit;

  @BeforeEach
  void clean() {
    jdbc.sql("TRUNCATE showtime, showtime_price, outbox_event").update();
    while (rabbit.receive("test.booking") != null) {
      // Drop events left by the previous test.
    }
  }

  @Test
  void publishesTheSeatsAndPricesOfANewShowtime() throws Exception {
    create(MOVIE, "2099-01-01T12:00:00Z", PRICES)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.endsAt").value("2099-01-01T14:00:00Z"))
        .andExpect(jsonPath("$.prices.VIP").value(120000));

    var message = rabbit.receive("test.booking", 10_000);
    assertThat(message).isNotNull();
    String event = new String(message.getBody(), StandardCharsets.UTF_8);
    EventContracts.assertValid(ShowtimeCreated.TYPE, event);
    assertThat(event).contains("\"price\":120000", "\"correlationId\":\"schedule-test\"");
    assertThat(lastCorrelationId).isEqualTo("schedule-test");
  }

  @Test
  void keepsTheRoomFreeDuringTheFilmAndCleaning() throws Exception {
    create(MOVIE, "2099-01-01T12:00:00Z", PRICES).andExpect(status().isCreated());

    create(MOVIE, "2099-01-01T14:14:59Z", PRICES)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ROOM_OCCUPIED"));
    create(MOVIE, "2099-01-01T14:15:00Z", PRICES).andExpect(status().isCreated());
  }

  @Test
  void onlyOneOfManySimultaneousRequestsGetsTheRoom() throws Exception {
    Callable<Integer> request =
        () -> create(MOVIE, "2099-01-01T12:00:00Z", PRICES).andReturn().getResponse().getStatus();
    try (var threads = Executors.newFixedThreadPool(8)) {
      List<Integer> statuses =
          threads.invokeAll(Collections.nCopies(8, request)).stream()
              .map(Future::resultNow)
              .toList();
      assertThat(statuses).containsOnly(201, 409);
      assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
    }
  }

  @Test
  void searchesByDayInVietnamTime() throws Exception {
    // 23:30 on 1 January and 03:00 on 2 January in Vietnam.
    create(MOVIE, "2099-01-01T16:30:00Z", PRICES).andExpect(status().isCreated());
    create(MOVIE, "2099-01-01T20:00:00Z", PRICES).andExpect(status().isCreated());

    mvc.perform(get("/api/v1/showtimes").param("date", "2099-01-02"))
        .andExpect(jsonPath("$[*].startsAt", contains("2099-01-01T20:00:00Z")));
    mvc.perform(
            get("/api/v1/showtimes")
                .param("date", "2099-01-01")
                .param("movieId", MOVIE.toString())
                .param("cinemaId", CINEMA.toString()))
        .andExpect(jsonPath("$", hasSize(1)));
    mvc.perform(
            get("/api/v1/showtimes")
                .param("date", "2099-01-01")
                .param("movieId", UUID.randomUUID().toString()))
        .andExpect(jsonPath("$", hasSize(0)));
    mvc.perform(get("/api/v1/showtimes")).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void cancellingStopsTheSaleFreesTheRoomAndPublishesOnce() throws Exception {
    String id = id(create(MOVIE, "2099-01-01T12:00:00Z", PRICES).andExpect(status().isCreated()));
    receive(ShowtimeCreated.TYPE);

    cancel(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    String event = receive(ShowtimeCancelled.TYPE);
    assertThat(event).contains(id);
    cancel(id).andExpect(status().isOk());
    assertThat(rabbit.receive("test.booking", 500)).as("a second event").isNull();

    mvc.perform(get("/api/v1/showtimes").param("date", "2099-01-01"))
        .andExpect(jsonPath("$", hasSize(0)));
    mvc.perform(
            get("/api/v1/showtimes").param("date", "2099-01-01").param("includeCancelled", "true"))
        .andExpect(jsonPath("$[*].id", contains(id)));
    create(MOVIE, "2099-01-01T12:00:00Z", PRICES).andExpect(status().isCreated());
  }

  @Test
  void onlyAnAdminCancelsAShowtimeThatHasNotStarted() throws Exception {
    String id = id(create(MOVIE, "2099-01-01T12:00:00Z", PRICES).andExpect(status().isCreated()));

    mvc.perform(post("/api/v1/showtimes/" + id + "/cancel").with(jwt()))
        .andExpect(status().isForbidden());
    jdbc.sql(
            "UPDATE showtime SET starts_at = now(), ends_at = now() + INTERVAL '2 hours' WHERE id = ?")
        .param(UUID.fromString(id))
        .update();
    cancel(id)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SHOWTIME_STARTED"));
    cancel(UUID.randomUUID().toString()).andExpect(status().isNotFound());
  }

  @Test
  void checksTheMovieRoomAndPrices() throws Exception {
    create(ENDED_MOVIE, "2099-01-01T12:00:00Z", PRICES)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("MOVIE_ENDED"));
    create(UUID.randomUUID(), "2099-01-01T12:00:00Z", PRICES)
        .andExpect(jsonPath("$.code").value("MOVIE_NOT_FOUND"));
    create(MOVIE, "2099-01-01T12:00:00Z", "{\"STANDARD\":90000}")
        .andExpect(jsonPath("$.code").value("PRICES_MISMATCH"));
    create(MOVIE, "2020-01-01T12:00:00Z", PRICES)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("startsAt"));
    mvc.perform(get("/api/v1/showtimes/" + UUID.randomUUID())).andExpect(status().isNotFound());
  }

  private ResultActions cancel(String id) throws Exception {
    return mvc.perform(
        post("/api/v1/showtimes/" + id + "/cancel")
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))));
  }

  private String id(ResultActions result) throws Exception {
    String body = result.andReturn().getResponse().getContentAsString();
    return body.replaceAll("(?s).*?\"id\":\"([^\"]+)\".*", "$1");
  }

  /** Returns the next event, checked against its contract. */
  private String receive(String type) {
    var message = rabbit.receive("test.booking", 10_000);
    assertThat(message).as(type).isNotNull();
    String event = new String(message.getBody(), StandardCharsets.UTF_8);
    assertThat(event).contains("\"type\":\"" + type + "\"");
    EventContracts.assertValid(type, event);
    return event;
  }

  private ResultActions create(UUID movie, String startsAt, String prices) throws Exception {
    return mvc.perform(
        post("/api/v1/showtimes")
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .header(CorrelationId.HEADER, "schedule-test")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"movieId\":\"%s\",\"roomId\":\"%s\",\"startsAt\":\"%s\",\"prices\":%s}"
                    .formatted(movie, ROOM, startsAt, prices)));
  }

  /** Stands in for both movie-service and cinema-service. */
  private static HttpServer startUpstream() {
    try {
      var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      server.setExecutor(Executors.newCachedThreadPool());
      server.createContext(
          "/",
          exchange -> {
            lastCorrelationId = exchange.getRequestHeaders().getFirst(CorrelationId.HEADER);
            String path = exchange.getRequestURI().getPath();
            int status = 200;
            String body = "{}";
            if (path.endsWith(ROOM.toString())) {
              body = room();
            } else if (path.endsWith(MOVIE.toString())) {
              body = movie(MOVIE, "NOW_SHOWING");
            } else if (path.endsWith(ENDED_MOVIE.toString())) {
              body = movie(ENDED_MOVIE, "ENDED");
            } else {
              status = 404;
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
          });
      server.start();
      return server;
    } catch (IOException ex) {
      throw new IllegalStateException(ex);
    }
  }

  private static String movie(UUID id, String status) {
    return """
    {"id":"%s","title":"Mưa đỏ","durationMinutes":120,"status":"%s","genres":[]}
    """
        .formatted(id, status);
  }

  private static String room() {
    return """
    {"id":"%s","name":"Room 1","cinemaId":"%s","cinemaName":"CGV","seats":[
      {"id":"%s","row":"A","number":1,"type":"STANDARD"},
      {"id":"%s","row":"B","number":1,"type":"VIP"}]}
    """
        .formatted(ROOM, CINEMA, UUID.randomUUID(), UUID.randomUUID());
  }
}
