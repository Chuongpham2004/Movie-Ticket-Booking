package org.example.cinema.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.example.cinema.messaging.EventContracts;
import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.MessagingContainers;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest(
    properties = {"cinema.outbox.poll-interval=100ms", "booking.expiry-check-interval=200ms"})
@AutoConfigureMockMvc
class BookingSagaIntegrationTests {

  private static final String OUTGOING = "test.outgoing";
  private static final UUID USER = UUID.randomUUID();

  @TestConfiguration
  @Import(MessagingContainers.class)
  static class Configuration {
    @Bean
    Declarables outgoingQueue() {
      return EventTopology.queue(
          OUTGOING,
          Events.PAYMENT_CREATE,
          Events.PAYMENT_CANCEL,
          Events.PAYMENT_REFUND,
          Events.BOOKING_CONFIRMED,
          Events.BOOKING_CANCELLED);
    }
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired RabbitTemplate rabbit;
  @Autowired RabbitMQContainer rabbitmq;
  @Autowired JsonMapper json;

  private UUID showtime;
  private List<UUID> seats;

  @BeforeEach
  void putAShowtimeOnSale() {
    while (rabbit.receive(OUTGOING) != null) {
      // Drop messages left by the previous test.
    }
    showtime = UUID.randomUUID();
    seats = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
    publishShowtime(Instant.now().plus(1, ChronoUnit.DAYS));
  }

  @Test
  void aPaidBookingGetsATicketAndKeepsItsSeats() throws Exception {
    UUID booking = book(USER, seats.get(0), seats.get(1));
    var create = expectMessage(Events.PAYMENT_CREATE, booking);
    assertThat(create.payload().get("amount").asLong()).isEqualTo(210_000);

    send(Events.PAYMENT_SUCCEEDED, booking);

    var confirmed = expectMessage(Events.BOOKING_CONFIRMED, booking);
    assertThat(confirmed.payload().get("seats").toString()).isEqualTo("[\"A1\",\"A2\"]");
    assertThat(confirmed.correlationId()).isEqualTo("saga-test-1");
    view(USER, booking)
        .andExpect(jsonPath("$.status").value("CONFIRMED"))
        .andExpect(
            jsonPath("$.ticketCode").value(confirmed.payload().get("ticketCode").asString()));
    assertThat(available()).isEqualTo(1);
  }

  @Test
  void aFailedPaymentFreesTheSeats() throws Exception {
    UUID booking = book(USER, seats.get(0));
    send(Events.PAYMENT_FAILED, booking);

    awaitState(booking, "PAYMENT_FAILED", "RELEASED");
    assertThat(available()).isEqualTo(3);
    book(UUID.randomUUID(), seats.get(0));
  }

  @Test
  void anUnpaidBookingExpiresAndFreesTheSeats() throws Exception {
    UUID booking = book(USER, seats.get(0));
    expectMessage(Events.PAYMENT_CREATE, booking);
    makeOverdue(booking);

    awaitState(booking, "EXPIRED", "RELEASED");
    assertThat(available()).isEqualTo(3);
    expectMessage(Events.PAYMENT_CANCEL, booking);
  }

  @Test
  void aPaymentAfterExpiryIsRefundedAndDoesNotTakeTheSeatBack() throws Exception {
    UUID late = book(USER, seats.get(0));
    makeOverdue(late);
    awaitState(late, "EXPIRED", "RELEASED");
    UUID newOwner = book(UUID.randomUUID(), seats.get(0));

    send(Events.PAYMENT_SUCCEEDED, late);
    awaitState(late, "EXPIRED", "REFUNDING");
    assertThat(seatOwner(seats.get(0))).isEqualTo(newOwner);

    // A second, distinct event must not ask for a second refund.
    send(Events.PAYMENT_SUCCEEDED, late);
    send(Events.PAYMENT_REFUNDED, late);
    awaitState(late, "EXPIRED", "COMPENSATED");
    assertThat(stored(Events.PAYMENT_REFUND, late)).isEqualTo(1);
  }

  @Test
  void aRepeatedPaymentEventConfirmsOnce() throws Exception {
    UUID booking = book(USER, seats.get(0));
    var paid = event(Events.PAYMENT_SUCCEEDED, booking, Map.of("bookingId", booking));
    send(paid);
    send(paid);
    send(Events.PAYMENT_SUCCEEDED, booking);
    send(Events.PAYMENT_FAILED, booking);

    awaitState(booking, "CONFIRMED", "COMPLETED");
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> rabbit.execute(c -> c.messageCount(EventListener.QUEUE)) == 0);
    Thread.sleep(300);
    awaitState(booking, "CONFIRMED", "COMPLETED");
    assertThat(stored(Events.BOOKING_CONFIRMED, booking)).isEqualTo(1);
  }

  @Test
  void cancellingTheShowtimeRefundsPaidBookingsAndReleasesTheRest() throws Exception {
    UUID paid = book(USER, seats.get(0), seats.get(1));
    send(Events.PAYMENT_SUCCEEDED, paid);
    awaitState(paid, "CONFIRMED", "COMPLETED");
    UUID unpaid = book(UUID.randomUUID(), seats.get(2));

    send(event(Events.SHOWTIME_CANCELLED, showtime, Map.of("showtimeId", showtime)));

    awaitState(paid, "CANCELLED", "REFUNDING");
    awaitState(unpaid, "CANCELLED", "RELEASED");
    assertThat(available()).isEqualTo(3);
    assertThat(stored(Events.PAYMENT_REFUND, paid)).isEqualTo(1);
    assertThat(stored(Events.PAYMENT_CANCEL, unpaid)).isEqualTo(1);
    assertThat(stored(Events.PAYMENT_REFUND, unpaid)).isZero();
    String email = storedBody(Events.BOOKING_CANCELLED, paid);
    EventContracts.assertValid(Events.BOOKING_CANCELLED, email);
    assertThat(email).contains("\"refundAmount\":210000", "\"seats\":[\"A1\",\"A2\"]");
    view(USER, paid).andExpect(jsonPath("$.refund").value("PENDING"));

    send(Events.PAYMENT_REFUNDED, paid);
    awaitState(paid, "CANCELLED", "COMPENSATED");
    view(USER, paid)
        .andExpect(jsonPath("$.status").value("CANCELLED"))
        .andExpect(jsonPath("$.refund").value("REFUNDED"));
    create(USER, newKey(), seats.get(0))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SHOWTIME_CANCELLED"));
  }

  @Test
  void aPaymentThatBeatsTheCancellationIsRefunded() throws Exception {
    UUID booking = book(USER, seats.get(0));
    send(event(Events.SHOWTIME_CANCELLED, showtime, Map.of("showtimeId", showtime)));
    awaitState(booking, "CANCELLED", "RELEASED");

    send(Events.PAYMENT_SUCCEEDED, booking);
    awaitState(booking, "CANCELLED", "REFUNDING");
    assertThat(available()).isEqualTo(3);
  }

  @Test
  void aRepeatedCancellationUndoesBookingsOnce() throws Exception {
    UUID booking = book(USER, seats.get(0));
    send(Events.PAYMENT_SUCCEEDED, booking);
    awaitState(booking, "CONFIRMED", "COMPLETED");

    send(event(Events.SHOWTIME_CANCELLED, showtime, Map.of("showtimeId", showtime)));
    send(event(Events.SHOWTIME_CANCELLED, showtime, Map.of("showtimeId", showtime)));
    awaitState(booking, "CANCELLED", "REFUNDING");
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> rabbit.execute(c -> c.messageCount(EventListener.QUEUE)) == 0);
    Thread.sleep(300);
    assertThat(stored(Events.PAYMENT_REFUND, booking)).isEqualTo(1);
    assertThat(stored(Events.BOOKING_CANCELLED, booking)).isEqualTo(1);
  }

  @Test
  void onlyOneOfFiftyCustomersGetsTheSeat() throws Exception {
    Callable<Integer> attempt =
        () ->
            create(UUID.randomUUID(), newKey(), seats.get(0), seats.get(1))
                .andReturn()
                .getResponse()
                .getStatus();
    List<Callable<Integer>> attempts = new ArrayList<>();
    for (int i = 0; i < 50; i++) {
      attempts.add(attempt);
    }
    try (var threads = Executors.newFixedThreadPool(50)) {
      List<Integer> statuses = threads.invokeAll(attempts).stream().map(Future::resultNow).toList();
      assertThat(statuses).containsOnly(201, 409);
      assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
    }
    assertThat(available()).isEqualTo(1);
  }

  @Test
  void holdsAllSeatsOrNone() throws Exception {
    book(USER, seats.get(1));

    create(UUID.randomUUID(), newKey(), seats.get(0), seats.get(1))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SEAT_TAKEN"))
        .andExpect(jsonPath("$.detail", containsString("A2")));
    assertThat(available()).isEqualTo(2);
  }

  @Test
  void repeatingARequestReturnsTheSameBooking() throws Exception {
    String key = newKey();
    UUID first = id(create(USER, key, seats.get(0)).andExpect(status().isCreated()));
    UUID second = id(create(USER, key, seats.get(0)).andExpect(status().isCreated()));
    assertThat(second).isEqualTo(first);

    create(USER, key, seats.get(1))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    assertThat(available()).isEqualTo(2);
  }

  @Test
  void aDoubleClickCreatesOneBooking() throws Exception {
    String key = newKey();
    Callable<UUID> click = () -> id(create(USER, key, seats.get(0)));
    try (var threads = Executors.newFixedThreadPool(2)) {
      var ids = threads.invokeAll(List.of(click, click)).stream().map(Future::resultNow).toList();
      assertThat(ids.get(0)).isEqualTo(ids.get(1));
    }
  }

  @Test
  void bookingsArePrivate() throws Exception {
    UUID owner = UUID.randomUUID();
    UUID booking = book(owner, seats.get(0));

    view(UUID.randomUUID(), booking).andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/bookings/" + booking)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/bookings").with(jwt().jwt(j -> j.subject(owner.toString()))))
        .andExpect(jsonPath("$[*].id", contains(booking.toString())));
  }

  @Test
  void showsWhichSeatsAreFree() throws Exception {
    book(USER, seats.get(0));
    mvc.perform(get("/api/v1/showtimes/" + showtime + "/seats"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(3)))
        .andExpect(jsonPath("$[0].label").value("A1"))
        .andExpect(jsonPath("$[0].available").value(false))
        .andExpect(jsonPath("$[1].available").value(true));
    mvc.perform(get("/api/v1/showtimes/" + UUID.randomUUID() + "/seats"))
        .andExpect(status().isNotFound());
  }

  @Test
  void rejectsBadRequests() throws Exception {
    create(USER, "short", seats.get(0)).andExpect(status().isBadRequest());
    create(USER, newKey()).andExpect(status().isBadRequest());
    create(USER, newKey(), UUID.randomUUID())
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SEAT_NOT_FOUND"));
    jdbc.sql("UPDATE showtime SET starts_at = now() WHERE id = ?").param(showtime).update();
    create(USER, newKey(), seats.get(0))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("SHOWTIME_STARTED"));
  }

  @Test
  void sellsSeatsWhileRabbitMqIsDownAndCatchesUpLater() throws Exception {
    var docker = DockerClientFactory.instance().client();
    docker.pauseContainerCmd(rabbitmq.getContainerId()).exec();
    UUID booking;
    try {
      booking = book(USER, seats.get(0));
      Thread.sleep(1_000);
      assertThat(stored(Events.PAYMENT_CREATE, booking)).isEqualTo(1);
    } finally {
      docker.unpauseContainerCmd(rabbitmq.getContainerId()).exec();
    }
    await()
        .atMost(Duration.ofSeconds(60))
        .until(() ->
            jdbc.sql(
                        """
                        SELECT count(*) FROM outbox_event
                        WHERE body LIKE '%' || ? || '%' AND published_at IS NOT NULL
                        """)
                    .param(booking.toString())
                    .query(Long.class)
                    .single()
                == 1);
  }

  // ---- helpers

  private void publishShowtime(Instant startsAt) {
    var seatList = new ArrayList<Map<String, Object>>();
    for (int i = 0; i < seats.size(); i++) {
      boolean vip = i == 1;
      seatList.add(
          Map.of(
              "seatId",
              seats.get(i),
              "row",
              "A",
              "number",
              i + 1,
              "type",
              vip ? "VIP" : "STANDARD",
              "price",
              vip ? 120_000 : 90_000));
    }
    send(
        event(
            Events.SHOWTIME_CREATED,
            showtime,
            Map.of(
                "showtimeId",
                showtime,
                "movieTitle",
                "Mưa đỏ",
                "cinemaName",
                "CGV",
                "roomName",
                "Room 1",
                "startsAt",
                startsAt.toString(),
                "seats",
                seatList)));
    await().atMost(Duration.ofSeconds(10)).until(() -> available() == 3);
  }

  private UUID book(UUID user, UUID... seatIds) throws Exception {
    return id(create(user, newKey(), seatIds).andExpect(status().isCreated()));
  }

  private ResultActions create(UUID user, String key, UUID... seatIds) throws Exception {
    return mvc.perform(
        post("/api/v1/bookings")
            .with(jwt().jwt(j -> j.subject(user.toString()).claim("email", "an@example.com")))
            .header("Idempotency-Key", key)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                json.writeValueAsString(
                    Map.of("showtimeId", showtime, "seatIds", List.of(seatIds)))));
  }

  private ResultActions view(UUID user, UUID booking) throws Exception {
    return mvc.perform(
        get("/api/v1/bookings/" + booking).with(jwt().jwt(j -> j.subject(user.toString()))));
  }

  private UUID id(ResultActions result) throws Exception {
    String body = result.andReturn().getResponse().getContentAsString();
    return UUID.fromString(json.readTree(body).get("id").asString());
  }

  private static String newKey() {
    return UUID.randomUUID().toString();
  }

  private void makeOverdue(UUID booking) {
    jdbc.sql("UPDATE booking SET expires_at = now() - INTERVAL '1 second' WHERE id = ?")
        .param(booking)
        .update();
  }

  private void awaitState(UUID booking, String status, String sagaState) {
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    jdbc.sql("SELECT status || '/' || saga_state FROM booking WHERE id = ?")
                        .param(booking)
                        .query(String.class)
                        .single())
                .isEqualTo(status + "/" + sagaState));
  }

  private long available() {
    return jdbc.sql(
            "SELECT count(*) FROM showtime_seat WHERE showtime_id = ? AND status = 'AVAILABLE'")
        .param(showtime)
        .query(Long.class)
        .single();
  }

  private UUID seatOwner(UUID seat) {
    return jdbc.sql("SELECT booking_id FROM showtime_seat WHERE seat_id = ?")
        .param(seat)
        .query(UUID.class)
        .single();
  }

  private long stored(String type, UUID booking) {
    return jdbc.sql(
            "SELECT count(*) FROM outbox_event WHERE type = ? AND body LIKE '%' || ? || '%'")
        .params(type, booking.toString())
        .query(Long.class)
        .single();
  }

  private String storedBody(String type, UUID booking) {
    return jdbc.sql("SELECT body FROM outbox_event WHERE type = ? AND body LIKE '%' || ? || '%'")
        .params(type, booking.toString())
        .query(String.class)
        .single();
  }

  /** Skips messages of bookings made by earlier tests. */
  private EventEnvelope expectMessage(String type, UUID booking) {
    while (true) {
      var message = rabbit.receive(OUTGOING, 10_000);
      assertThat(message).as(type).isNotNull();
      String body = new String(message.getBody(), StandardCharsets.UTF_8);
      var event = json.readValue(body, EventEnvelope.class);
      if (event.aggregateId().equals(booking.toString())) {
        assertThat(event.type()).isEqualTo(type);
        EventContracts.assertValid(type, body);
        return event;
      }
    }
  }

  private EventEnvelope event(String type, UUID aggregate, Object payload) {
    return new EventEnvelope(
        UUID.randomUUID(),
        type,
        1,
        Instant.now(),
        "saga-test-1",
        aggregate.toString(),
        json.valueToTree(payload));
  }

  private void send(String type, UUID booking) {
    send(event(type, booking, Map.of("bookingId", booking)));
  }

  private void send(EventEnvelope event) {
    rabbit.convertAndSend(EventTopology.EVENTS_EXCHANGE, event.type(), event);
  }
}
