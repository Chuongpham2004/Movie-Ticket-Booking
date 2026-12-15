package org.example.cinema.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.example.cinema.messaging.EventContracts;
import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.MessagingContainers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest(properties = "notification.send-interval=100ms")
@Import(MessagingContainers.class)
class NotificationIntegrationTests {

  @MockitoBean JavaMailSender mail;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;
  @Autowired MeterRegistry metrics;

  private final UUID booking = UUID.randomUUID();

  @Test
  void countersExistBeforeTheFirstEmail() {
    for (String result : List.of("sent", "retried", "failed")) {
      assertThat(metrics.find("cinema.emails").tag("result", result).counter()).isNotNull();
    }
  }

  @Test
  void sendsOneTicketEmailEvenWhenTheEventIsRepeated() throws Exception {
    var first = confirmed();
    publish(first);
    publish(first);
    publish(confirmed());

    awaitStatus("SENT");
    Thread.sleep(500);
    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mail, times(1)).send(sent.capture());
    assertThat(sent.getValue().getTo()).containsExactly("an@example.com");
    assertThat(sent.getValue().getSubject()).isEqualTo("Vé xem phim của bạn: Mưa đỏ");
    assertThat(sent.getValue().getText())
        .contains("ABCD234567", "A1, A2", "19:00 ngày 01/01/2099", "210.000 đ");
  }

  @Test
  void sendsTheCancellationNoticeAfterTheTicket() {
    publish(confirmed());
    awaitStatus("SENT");
    var cancelled =
        new CancellationEmail(
            booking,
            "an@example.com",
            "ABCD234567",
            "Mưa đỏ",
            "CGV",
            "Room 1",
            Instant.parse("2099-01-01T12:00:00Z"),
            List.of("A1", "A2"),
            210_000);
    var event =
        new EventEnvelope(
            UUID.randomUUID(),
            "booking.cancelled",
            1,
            Instant.now(),
            "notification-test",
            booking.toString(),
            json.valueToTree(cancelled));
    publish(event);
    publish(event);

    var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> verify(mail, times(2)).send(sent.capture()));
    SimpleMailMessage notice = sent.getAllValues().getLast();
    assertThat(notice.getSubject()).isEqualTo("Suất chiếu đã bị hủy: Mưa đỏ");
    assertThat(notice.getText()).contains("ABCD234567", "A1, A2", "hoàn lại toàn bộ 210.000 đ");
    // The mail is handed over before the transaction that marks it SENT commits.
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    jdbc.sql("SELECT status FROM cancellation_email WHERE booking_id = ?")
                        .param(booking)
                        .query(String.class)
                        .single())
                .isEqualTo("SENT"));
  }

  @Test
  void retriesWhenTheMailServerIsDown() {
    doThrow(new MailSendException("down")).when(mail).send(any(SimpleMailMessage.class));
    publish(confirmed());
    await().atMost(Duration.ofSeconds(10)).until(() -> attempts() == 1);
    awaitStatus("PENDING");

    doNothing().when(mail).send(any(SimpleMailMessage.class));
    makeDue();
    awaitStatus("SENT");
  }

  @Test
  void givesUpAfterTheLastAttempt() {
    doThrow(new MailSendException("down")).when(mail).send(any(SimpleMailMessage.class));
    publish(confirmed());
    await().atMost(Duration.ofSeconds(10)).until(() -> attempts() == 1);
    jdbc.sql("UPDATE notification SET attempts = 11 WHERE booking_id = ?").param(booking).update();
    makeDue();
    awaitStatus("FAILED");
  }

  private EventEnvelope confirmed() {
    var payload =
        new TicketEmail(
            booking,
            "an@example.com",
            "ABCD234567",
            "Mưa đỏ",
            "CGV",
            "Room 1",
            Instant.parse("2099-01-01T12:00:00Z"),
            List.of("A1", "A2"),
            210_000);
    return new EventEnvelope(
        UUID.randomUUID(),
        "booking.confirmed",
        1,
        Instant.now(),
        "notification-test",
        booking.toString(),
        json.valueToTree(payload));
  }

  private void publish(EventEnvelope event) {
    EventContracts.assertValid(event.type(), json.writeValueAsString(event));
    rabbit.convertAndSend(EventTopology.EVENTS_EXCHANGE, event.type(), event);
  }

  private void makeDue() {
    jdbc.sql("UPDATE notification SET next_attempt_at = now() WHERE booking_id = ?")
        .param(booking)
        .update();
  }

  private int attempts() {
    return jdbc.sql("SELECT attempts FROM notification WHERE booking_id = ?")
        .param(booking)
        .query(Integer.class)
        .optional()
        .orElse(0);
  }

  private void awaitStatus(String status) {
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(
                    jdbc.sql("SELECT status FROM notification WHERE booking_id = ?")
                        .param(booking)
                        .query(String.class)
                        .optional())
                .contains(status));
  }
}
