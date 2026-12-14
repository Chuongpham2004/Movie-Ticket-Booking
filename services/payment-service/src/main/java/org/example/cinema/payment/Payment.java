package org.example.cinema.payment;

import java.time.Instant;
import java.util.UUID;

record Payment(
    UUID id, UUID bookingId, UUID userId, long amount, Status status, Instant expiresAt) {

  enum Status {
    PENDING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    REFUNDED
  }
}
