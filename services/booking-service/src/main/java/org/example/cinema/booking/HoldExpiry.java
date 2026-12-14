package org.example.cinema.booking;

import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Frees seats whose payment deadline has passed. */
@Component
class HoldExpiry {

  private final BookingSaga saga;
  private final BookingRepository bookings;

  HoldExpiry(BookingSaga saga, BookingRepository bookings) {
    this.saga = saga;
    this.bookings = bookings;
  }

  @Scheduled(fixedDelayString = "${booking.expiry-check-interval}")
  void expireOverdueHolds() {
    try (var ignored = MDC.putCloseable("correlationId", UUID.randomUUID().toString())) {
      while (saga.expireNext()) {
        // One transaction per booking keeps locks short.
      }
    }
  }

  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
  void deleteOldIdempotencyKeys() {
    bookings.deleteOldKeys();
  }
}
