package org.example.cinema.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest(
    properties = {
      "spring.config.import=classpath:cinema-messaging.yaml",
      "spring.rabbitmq.listener.simple.retry.initial-interval=10ms",
      "cinema.outbox.poll-interval=50ms"
    })
class MessagingIntegrationTests {

  record Handled(EventEnvelope event, String mdcCorrelationId) {}

  @SpringBootApplication
  static class App {
    final List<Handled> handled = new CopyOnWriteArrayList<>();
    @Autowired Inbox inbox;

    @Bean
    @ServiceConnection
    static PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17-alpine");
    }

    @Bean
    @ServiceConnection
    static RabbitMQContainer rabbitmq() {
      return new RabbitMQContainer("rabbitmq:4-management-alpine");
    }

    @Bean
    Declarables testQueue() {
      return EventTopology.queue("test.events", "test.created", "test.poison");
    }

    @RabbitListener(queues = "test.events")
    void on(EventEnvelope event) {
      inbox.process(
          event,
          e -> {
            if (e.type().equals("test.poison")) {
              throw new IllegalStateException("cannot handle");
            }
            handled.add(new Handled(e, MDC.get("correlationId")));
          });
    }
  }

  @Autowired App app;
  @Autowired Outbox outbox;
  @Autowired TransactionTemplate transaction;
  @Autowired RabbitTemplate rabbit;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  @BeforeEach
  void reset() {
    app.handled.clear();
  }

  @Test
  void deliversACommittedEventWithItsCorrelationId() {
    UUID id;
    try (var ignored = MDC.putCloseable("correlationId", "corr-123456")) {
      id = transaction.execute(s -> outbox.add("test.created", 42, Map.of("seat", "A1")));
    }

    await().atMost(Duration.ofSeconds(10)).until(() -> app.handled.size() == 1);
    Handled handled = app.handled.getFirst();
    assertThat(handled.event().messageId()).isEqualTo(id);
    assertThat(handled.event().aggregateId()).isEqualTo("42");
    assertThat(handled.event().payload().get("seat").asString()).isEqualTo("A1");
    assertThat(handled.mdcCorrelationId()).isEqualTo("corr-123456");
    await().atMost(Duration.ofSeconds(5)).until(() -> isPublished(id));
  }

  @Test
  void doesNotSendAnEventFromARolledBackTransaction() {
    UUID id =
        transaction.execute(s -> {
          s.setRollbackOnly();
          return outbox.add("test.created", 1, Map.of());
        });

    assertThat(
            jdbc.sql("SELECT count(*) FROM outbox_event WHERE message_id = ?")
                .param(id)
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  void refusesToStoreAnEventOutsideATransaction() {
    assertThatThrownBy(() -> outbox.add("test.created", 1, Map.of()))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void handlesARedeliveredMessageOnce() {
    var duplicate = event("test.created");
    var last = event("test.created");
    send(duplicate);
    send(duplicate);
    send(last);

    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> app.handled.stream().anyMatch(h -> h.event().equals(last)));
    assertThat(app.handled)
        .extracting(h -> h.event().messageId())
        .containsExactly(duplicate.messageId(), last.messageId());
  }

  @Test
  void movesAMessageThatKeepsFailingToTheDeadLetterQueue() {
    var poison = event("test.poison");
    send(poison);

    var dead = rabbit.receive("test.events.dlq", 15_000);
    assertThat(dead).isNotNull();
    assertThat(new String(dead.getBody())).contains(poison.messageId().toString());
  }

  @Test
  void keepsAnEventNobodyListensToForRetry() {
    UUID id = transaction.execute(s -> outbox.add("test.unbound", 1, Map.of()));

    await()
        .atMost(Duration.ofSeconds(10))
        .until(() ->
            jdbc.sql("SELECT attempts FROM outbox_event WHERE message_id = ?")
                    .param(id)
                    .query(Integer.class)
                    .single()
                > 0);
    assertThat(isPublished(id)).isFalse();
  }

  private boolean isPublished(UUID id) {
    return jdbc.sql("SELECT published_at IS NOT NULL FROM outbox_event WHERE message_id = ?")
        .param(id)
        .query(Boolean.class)
        .single();
  }

  private EventEnvelope event(String type) {
    return new EventEnvelope(
        UUID.randomUUID(), type, 1, Instant.EPOCH, "corr-123456", "1", json.createObjectNode());
  }

  private void send(EventEnvelope event) {
    rabbit.convertAndSend(EventTopology.EVENTS_EXCHANGE, event.type(), event);
  }
}
