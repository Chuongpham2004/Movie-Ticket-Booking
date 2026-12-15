package org.example.cinema.notification;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends stored emails, retrying for about two hours. SMTP has no transactions: if the service dies
 * between sending and saving, the customer gets the same ticket twice, which beats not at all.
 */
@Component
class EmailSender {

  private static final Logger log = LoggerFactory.getLogger(EmailSender.class);
  private static final int MAX_ATTEMPTS = 12;

  private final JdbcClient jdbc;
  private final JavaMailSender mail;
  private final TransactionTemplate transaction;
  private final MeterRegistry metrics;
  private final String from;

  EmailSender(
      JdbcClient jdbc,
      JavaMailSender mail,
      PlatformTransactionManager transactions,
      MeterRegistry metrics,
      @Value("${notification.from}") String from) {
    this.jdbc = jdbc;
    this.mail = mail;
    this.transaction = new TransactionTemplate(transactions);
    this.metrics = metrics;
    this.from = from;
    // Prometheus cannot see the first event of a counter that did not exist before it, and the
    // first failed email must already raise an alert.
    for (String result : List.of("sent", "retried", "failed")) {
      metrics.counter("cinema.emails", "result", result);
    }
  }

  /** {@code source} is the table the email is stored in. */
  record Pending(
      String source,
      UUID id,
      UUID bookingId,
      String correlationId,
      String recipient,
      String subject,
      String body,
      int attempts) {}

  @Scheduled(fixedDelayString = "${notification.send-interval}")
  void sendPending() {
    for (String table : Email.TABLES) {
      while (Boolean.TRUE.equals(transaction.execute(status -> sendNext(table)))) {
        // One transaction per email.
      }
    }
  }

  /** Returns false when nothing is due. */
  private boolean sendNext(String table) {
    var next =
        jdbc.sql(
                """
                SELECT '%1$s' AS source, id, booking_id, correlation_id, recipient, subject, body,
                       attempts
                FROM %1$s WHERE status = 'PENDING' AND next_attempt_at <= now()
                ORDER BY next_attempt_at LIMIT 1 FOR UPDATE SKIP LOCKED
                """
                    .formatted(table))
            .query(Pending.class)
            .optional();
    next.ifPresent(email -> {
      try (var ignored = MDC.putCloseable("correlationId", email.correlationId())) {
        send(email);
      }
    });
    return next.isPresent();
  }

  private void send(Pending email) {
    var message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(email.recipient());
    message.setSubject(email.subject());
    message.setText(email.body());
    try {
      mail.send(message);
      jdbc.sql(
              "UPDATE %s SET status = 'SENT', sent_at = now(), attempts = attempts + 1 WHERE id = ?"
                  .formatted(email.source()))
          .param(email.id())
          .update();
      metrics.counter("cinema.emails", "result", "sent").increment();
      log.info("Sent an email about booking {}", email.bookingId());
    } catch (MailException ex) {
      retryLater(email, ex);
    }
  }

  /** The exception's message may contain the address, so only its type is logged. */
  private void retryLater(Pending email, MailException cause) {
    int attempts = email.attempts() + 1;
    boolean giveUp = attempts >= MAX_ATTEMPTS;
    jdbc.sql(
            """
            UPDATE %s SET attempts = :attempts, status = :status,
                next_attempt_at = now() + LEAST(1800, 5 * power(2, :attempts)) * INTERVAL '1 second'
            WHERE id = :id
            """
                .formatted(email.source()))
        .param("attempts", attempts)
        .param("status", giveUp ? "FAILED" : "PENDING")
        .param("id", email.id())
        .update();
    metrics.counter("cinema.emails", "result", giveUp ? "failed" : "retried").increment();
    log.warn(
        "Email about booking {} not sent, attempt {} of {}: {}",
        email.bookingId(),
        attempts,
        MAX_ATTEMPTS,
        cause.getClass().getSimpleName());
  }
}
