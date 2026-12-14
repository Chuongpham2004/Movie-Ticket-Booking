package org.example.cinema.booking;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import org.example.cinema.booking.Booking.Status;
import org.springframework.stereotype.Component;

@Component
class BookingMetrics {

  private final MeterRegistry registry;

  /** Registers every counter at zero, so rates are right from the first increment. */
  BookingMetrics(MeterRegistry registry) {
    this.registry = registry;
    for (Status status : Status.values()) {
      count(status, 0);
    }
    registry.counter("cinema.seat.conflicts");
    registry.counter("cinema.saga.compensations");
  }

  void entered(Status status) {
    count(status, 1);
  }

  void seatConflict() {
    registry.counter("cinema.seat.conflicts").increment();
  }

  void compensation() {
    registry.counter("cinema.saga.compensations").increment();
  }

  private void count(Status status, int amount) {
    registry
        .counter("cinema.bookings", "status", status.name().toLowerCase(Locale.ROOT))
        .increment(amount);
  }
}
