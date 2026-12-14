package org.example.cinema.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.example.cinema.messaging.EventContracts;
import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.MessagingContainers;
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
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest(properties = "cinema.outbox.poll-interval=100ms")
@AutoConfigureMockMvc
class PaymentIntegrationTests {

  private static final String OUTGOING = "test.outgoing";

  @TestConfiguration
  @Import(MessagingContainers.class)
  static class Configuration {
    @Bean
    Declarables outgoingQueue() {
      return EventTopology.queue(
          OUTGOING, "payment.succeeded", "payment.failed", "payment.refunded");
    }
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired RabbitTemplate rabbit;
  @Autowired JsonMapper json;

  private final UUID user = UUID.randomUUID();
  private final UUID booking = UUID.randomUUID();

  @Test
  void payingTwiceChargesOnce() throws Exception {
    createPayment(Instant.now().plusSeconds(300));

    confirm(user, "SUCCESS")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    confirm(user, "SUCCESS").andExpect(status().isOk());
    confirm(user, "FAILURE")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PAYMENT_CLOSED"));

    expectEvent("payment.succeeded");
    assertThat(storedEvents()).isEqualTo(1);
  }

  @Test
  void reportsADeclinedPayment() throws Exception {
    createPayment(Instant.now().plusSeconds(300));
    confirm(user, "FAILURE").andExpect(jsonPath("$.status").value("FAILED"));
    expectEvent("payment.failed");
  }

  @Test
  void refundsASuccessfulPaymentOnce() throws Exception {
    createPayment(Instant.now().plusSeconds(300));
    confirm(user, "SUCCESS").andExpect(status().isOk());

    send("payment.refund", Map.of("bookingId", booking));
    send("payment.refund", Map.of("bookingId", booking));
    awaitStatus("REFUNDED");
    expectEvent("payment.succeeded");
    expectEvent("payment.refunded");
    Thread.sleep(300);
    assertThat(storedEvents()).isEqualTo(2);
  }

  @Test
  void refusesPaymentAfterCancellationOrExpiry() throws Exception {
    createPayment(Instant.now().minusSeconds(1));
    confirm(user, "SUCCESS")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PAYMENT_EXPIRED"));

    send("payment.cancel", Map.of("bookingId", booking));
    awaitStatus("CANCELLED");
    confirm(user, "SUCCESS").andExpect(jsonPath("$.code").value("PAYMENT_CLOSED"));
    assertThat(storedEvents()).isZero();
  }

  @Test
  void cancellingDoesNotUndoASuccessfulPayment() throws Exception {
    createPayment(Instant.now().plusSeconds(300));
    confirm(user, "SUCCESS").andExpect(status().isOk());
    send("payment.cancel", Map.of("bookingId", booking));
    Thread.sleep(500);
    awaitStatus("SUCCEEDED");
  }

  @Test
  void paymentsArePrivate() throws Exception {
    createPayment(Instant.now().plusSeconds(300));
    confirm(UUID.randomUUID(), "SUCCESS")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    mvc.perform(get("/api/v1/payments/" + booking).with(jwt().jwt(j -> j.subject(user.toString()))))
        .andExpect(jsonPath("$.amount").value(90_000));
    mvc.perform(get("/api/v1/payments/" + booking)).andExpect(status().isUnauthorized());
  }

  private void createPayment(Instant expiresAt) {
    send(
        "payment.create",
        Map.of(
            "bookingId",
            booking,
            "userId",
            user,
            "amount",
            90_000,
            "expiresAt",
            expiresAt.toString()));
    awaitStatus("PENDING");
  }

  private ResultActions confirm(UUID as, String outcome) throws Exception {
    return mvc.perform(
        post("/api/v1/payments/" + booking + "/confirm")
            .with(jwt().jwt(j -> j.subject(as.toString())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"outcome\":\"%s\"}".formatted(outcome)));
  }

  private void send(String type, Object payload) {
    var event =
        new EventEnvelope(
            UUID.randomUUID(),
            type,
            1,
            Instant.now(),
            "payment-test",
            booking.toString(),
            json.valueToTree(payload));
    EventContracts.assertValid(type, json.writeValueAsString(event));
    rabbit.convertAndSend(EventTopology.EVENTS_EXCHANGE, type, event);
  }

  private void expectEvent(String type) {
    while (true) {
      var message = rabbit.receive(OUTGOING, 10_000);
      assertThat(message).as(type).isNotNull();
      String body = new String(message.getBody(), StandardCharsets.UTF_8);
      if (body.contains(booking.toString())) {
        EventContracts.assertValid(type, body);
        return;
      }
    }
  }

  private void awaitStatus(String status) {
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    jdbc.sql("SELECT status FROM payment WHERE booking_id = ?")
                        .param(booking)
                        .query(String.class)
                        .optional())
                .contains(status));
  }

  private long storedEvents() {
    return jdbc.sql("SELECT count(*) FROM outbox_event WHERE body LIKE '%' || ? || '%'")
        .param(booking.toString())
        .query(Long.class)
        .single();
  }
}
