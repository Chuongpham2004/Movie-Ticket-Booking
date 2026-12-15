package org.example.cinema.booking;

import org.example.cinema.messaging.EventEnvelope;
import org.example.cinema.messaging.EventTopology;
import org.example.cinema.messaging.Inbox;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class EventListener {

  static final String QUEUE = "booking.events";

  private final Inbox inbox;
  private final BookingSaga saga;
  private final SeatRepository seats;
  private final JsonMapper json;

  EventListener(Inbox inbox, BookingSaga saga, SeatRepository seats, JsonMapper json) {
    this.inbox = inbox;
    this.saga = saga;
    this.seats = seats;
    this.json = json;
  }

  @Configuration(proxyBeanMethods = false)
  static class Topology {
    @Bean
    Declarables bookingQueue() {
      return EventTopology.queue(
          QUEUE,
          Events.SHOWTIME_CREATED,
          Events.SHOWTIME_CANCELLED,
          Events.PAYMENT_SUCCEEDED,
          Events.PAYMENT_FAILED,
          Events.PAYMENT_REFUNDED);
    }
  }

  @RabbitListener(queues = QUEUE)
  void on(EventEnvelope event) {
    inbox.process(event, this::handle);
  }

  private void handle(EventEnvelope event) {
    switch (event.type()) {
      case Events.SHOWTIME_CREATED ->
          seats.insertShowtime(read(event, Events.ShowtimeCreated.class));
      case Events.SHOWTIME_CANCELLED ->
          saga.showtimeCancelled(read(event, Events.ShowtimeCancelled.class).showtimeId());
      case Events.PAYMENT_SUCCEEDED ->
          saga.paymentSucceeded(read(event, Events.BookingReference.class).bookingId());
      case Events.PAYMENT_FAILED ->
          saga.paymentFailed(read(event, Events.BookingReference.class).bookingId());
      case Events.PAYMENT_REFUNDED ->
          saga.paymentRefunded(read(event, Events.BookingReference.class).bookingId());
      default -> throw new IllegalArgumentException("Unexpected event type " + event.type());
    }
  }

  private <T> T read(EventEnvelope event, Class<T> type) {
    return json.treeToValue(event.payload(), type);
  }
}
