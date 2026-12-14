package org.example.cinema.payment;

import java.time.Instant;
import java.util.UUID;
import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.Inbox;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Commands from the booking saga. */
@Component
class PaymentCommands {

  private static final String QUEUE = "payment.commands";

  private final Inbox inbox;
  private final PaymentRepository payments;
  private final PaymentService service;
  private final JsonMapper json;

  PaymentCommands(
      Inbox inbox, PaymentRepository payments, PaymentService service, JsonMapper json) {
    this.inbox = inbox;
    this.payments = payments;
    this.service = service;
    this.json = json;
  }

  record Create(UUID bookingId, UUID userId, long amount, Instant expiresAt) {}

  @Configuration(proxyBeanMethods = false)
  static class Topology {
    @Bean
    Declarables paymentQueue() {
      return EventTopology.queue(QUEUE, "payment.create", "payment.cancel", "payment.refund");
    }
  }

  @RabbitListener(queues = QUEUE)
  void on(EventEnvelope event) {
    inbox.process(event, this::handle);
  }

  private void handle(EventEnvelope event) {
    switch (event.type()) {
      case "payment.create" -> {
        Create create = json.treeToValue(event.payload(), Create.class);
        payments.insert(create.bookingId(), create.userId(), create.amount(), create.expiresAt());
      }
      case "payment.cancel" -> service.cancel(UUID.fromString(event.aggregateId()));
      case "payment.refund" -> service.refund(UUID.fromString(event.aggregateId()));
      default -> throw new IllegalArgumentException("Unexpected event type " + event.type());
    }
  }
}
