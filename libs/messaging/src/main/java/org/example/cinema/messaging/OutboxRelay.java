package org.example.cinema.messaging;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes stored events and marks them only after the broker confirms. A crash between the two
 * sends the event again, which is why consumers go through {@link Inbox}.
 */
public class OutboxRelay {

  private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
  private static final int BATCH_SIZE = 50;
  private static final long CONFIRM_TIMEOUT_SECONDS = 5;

  private final JdbcClient jdbc;
  private final RabbitTemplate rabbit;
  private final TransactionTemplate transaction;

  OutboxRelay(JdbcClient jdbc, RabbitTemplate rabbit, TransactionTemplate transaction) {
    this.jdbc = jdbc;
    this.rabbit = rabbit;
    this.transaction = transaction;
  }

  record Pending(long id, UUID messageId, String type, String body) {}

  @Scheduled(fixedDelayString = "${cinema.outbox.poll-interval:500ms}")
  public void publishPending() {
    transaction.executeWithoutResult(status -> publishBatch());
  }

  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
  public void deleteOldRows() {
    jdbc.sql("DELETE FROM outbox_event WHERE published_at < now() - INTERVAL '7 days'").update();
    jdbc.sql("DELETE FROM processed_message WHERE processed_at < now() - INTERVAL '30 days'")
        .update();
  }

  private void publishBatch() {
    List<Pending> batch =
        jdbc.sql(
                """
                SELECT id, message_id, type, body FROM outbox_event
                WHERE published_at IS NULL AND next_attempt_at <= now()
                ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED
                """)
            .param(BATCH_SIZE)
            .query(Pending.class)
            .list();
    for (Pending event : batch) {
      try {
        publish(event);
        jdbc.sql("UPDATE outbox_event SET published_at = now() WHERE id = ?")
            .param(event.id())
            .update();
      } catch (AmqpException | TimeoutException | ExecutionException ex) {
        postpone(event, ex);
        // The broker is probably unavailable: keep the rest for the next run.
        return;
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        return;
      } catch (RejectedEventException ex) {
        postpone(event, ex);
      }
    }
  }

  private void publish(Pending event)
      throws InterruptedException, ExecutionException, TimeoutException {
    var message =
        MessageBuilder.withBody(event.body().getBytes(StandardCharsets.UTF_8))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setMessageId(event.messageId().toString())
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .build();
    var confirmation = new CorrelationData(event.messageId().toString());
    rabbit.send(EventTopology.EVENTS_EXCHANGE, event.type(), message, confirmation);
    var confirm = confirmation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    if (!confirm.ack()) {
      throw new RejectedEventException("Broker rejected the event: " + confirm.reason());
    }
    if (confirmation.getReturned() != null) {
      throw new RejectedEventException("No queue is bound to " + event.type());
    }
  }

  /** Waits 2, 4, 8... seconds, at most one minute. */
  private void postpone(Pending event, Exception cause) {
    log.warn(
        "Event {} ({}) not published, will retry: {}",
        event.messageId(),
        event.type(),
        cause.toString());
    jdbc.sql(
            """
            UPDATE outbox_event
            SET attempts = attempts + 1,
                last_error = ?,
                next_attempt_at = now() + LEAST(60, power(2, LEAST(attempts + 1, 6))) * INTERVAL '1 second'
            WHERE id = ?
            """)
        .params(String.valueOf(cause.getMessage()), event.id())
        .update();
  }

  private static class RejectedEventException extends RuntimeException {
    RejectedEventException(String message) {
      super(message);
    }
  }
}
