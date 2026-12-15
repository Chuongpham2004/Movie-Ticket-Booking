package org.example.cinema.booking;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Messages this service exchanges, described in contracts/events. */
final class Events {

  static final String SHOWTIME_CREATED = "showtime.created";
  static final String SHOWTIME_CANCELLED = "showtime.cancelled";
  static final String PAYMENT_CREATE = "payment.create";
  static final String PAYMENT_CANCEL = "payment.cancel";
  static final String PAYMENT_REFUND = "payment.refund";
  static final String PAYMENT_SUCCEEDED = "payment.succeeded";
  static final String PAYMENT_FAILED = "payment.failed";
  static final String PAYMENT_REFUNDED = "payment.refunded";
  static final String BOOKING_CONFIRMED = "booking.confirmed";
  static final String BOOKING_CANCELLED = "booking.cancelled";

  private Events() {}

  record ShowtimeCreated(
      UUID showtimeId,
      String movieTitle,
      String cinemaName,
      String roomName,
      Instant startsAt,
      List<Seat> seats) {

    record Seat(UUID seatId, String row, int number, String type, long price) {}
  }

  record ShowtimeCancelled(UUID showtimeId) {}

  record PaymentCreate(UUID bookingId, UUID userId, long amount, Instant expiresAt) {}

  record BookingReference(UUID bookingId) {}

  record BookingConfirmed(
      UUID bookingId,
      String email,
      String ticketCode,
      String movieTitle,
      String cinemaName,
      String roomName,
      Instant startsAt,
      List<String> seats,
      long totalAmount) {}

  record BookingCancelled(
      UUID bookingId,
      String email,
      String ticketCode,
      String movieTitle,
      String cinemaName,
      String roomName,
      Instant startsAt,
      List<String> seats,
      long refundAmount) {}
}
