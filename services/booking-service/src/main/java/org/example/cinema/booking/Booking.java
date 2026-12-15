package org.example.cinema.booking;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

record Booking(
    UUID id,
    UUID userId,
    String userEmail,
    UUID showtimeId,
    String movieTitle,
    String cinemaName,
    String roomName,
    Instant startsAt,
    Status status,
    SagaState sagaState,
    long totalAmount,
    String ticketCode,
    Instant expiresAt,
    Instant createdAt,
    List<Seat> seats) {

  enum Status {
    PENDING_PAYMENT,
    CONFIRMED,
    PAYMENT_FAILED,
    EXPIRED,
    CANCELLED
  }

  enum SagaState {
    AWAITING_PAYMENT,
    COMPLETED,
    RELEASED,
    REFUNDING,
    COMPENSATED
  }

  /** Where the money is when a booking was undone after payment; null when nothing is owed. */
  enum Refund {
    PENDING,
    REFUNDED
  }

  Refund refund() {
    return switch (sagaState) {
      case REFUNDING -> Refund.PENDING;
      case COMPENSATED -> Refund.REFUNDED;
      default -> null;
    };
  }

  record Seat(UUID seatId, String label, String type, long price) {}

  Booking withSeats(List<Seat> seats) {
    return new Booking(
        id,
        userId,
        userEmail,
        showtimeId,
        movieTitle,
        cinemaName,
        roomName,
        startsAt,
        status,
        sagaState,
        totalAmount,
        ticketCode,
        expiresAt,
        createdAt,
        seats);
  }
}
