package org.example.cinema.notification;

import java.util.UUID;
import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.Inbox;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Stores the emails to send, so a mail server outage never blocks the queue. */
@Component
class BookingEvents {

  private static final String QUEUE = "notification.events";

  private final Inbox inbox;
  private final JdbcClient jdbc;
  private final JsonMapper json;

  BookingEvents(Inbox inbox, JdbcClient jdbc, JsonMapper json) {
    this.inbox = inbox;
    this.jdbc = jdbc;
    this.json = json;
  }

  @Configuration(proxyBeanMethods = false)
  static class Topology {
    @Bean
    Declarables notificationQueue() {
      return EventTopology.queue(QUEUE, "booking.confirmed", "booking.cancelled");
    }
  }

  @RabbitListener(queues = QUEUE)
  void on(EventEnvelope event) {
    inbox.process(event, this::store);
  }

  private void store(EventEnvelope event) {
    Email email =
        switch (event.type()) {
          case "booking.confirmed" -> json.treeToValue(event.payload(), TicketEmail.class);
          case "booking.cancelled" -> json.treeToValue(event.payload(), CancellationEmail.class);
          default -> throw new IllegalArgumentException("Unexpected event type " + event.type());
        };
    jdbc.sql(
            """
            INSERT INTO %s (id, booking_id, correlation_id, recipient, subject, body)
            VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (booking_id) DO NOTHING
            """
                .formatted(email.table()))
        .params(
            UUID.randomUUID(),
            email.bookingId(),
            event.correlationId(),
            email.email(),
            email.subject(),
            email.body())
        .update();
  }
}
