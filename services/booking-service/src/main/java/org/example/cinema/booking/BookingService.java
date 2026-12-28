package org.example.cinema.booking;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

import org.example.cinema.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class BookingService {

  private final BookingRepository bookings;
  private final SeatRepository seats;
  private final BookingSaga saga;
  private final BookingProperties properties;
  private final BookingMetrics metrics;

  BookingService(
      BookingRepository bookings,
      SeatRepository seats,
      BookingSaga saga,
      BookingProperties properties,
      BookingMetrics metrics) {
    this.bookings = bookings;
    this.seats = seats;
    this.saga = saga;
    this.properties = properties;
    this.metrics = metrics;
  }

  /** Holds all requested seats or none, and starts the payment saga in the same transaction. */
  @Transactional
  public Booking create(
      UUID userId, String email, String idempotencyKey, UUID showtimeId, Set<UUID> seatIds) {
    UUID id = UUID.randomUUID();
    String request = showtimeId + ":" + new TreeSet<>(seatIds);
    var previous = bookings.claimKey(userId, idempotencyKey, request, id);
    if (previous.isPresent()) {
      if (!previous.get().request().equals(request)) {
        throw ApiException.unprocessable(
            "IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was used for a different request");
      }
      return get(userId, previous.get().bookingId());
    }

    requireOnSale(showtimeId);
    List<SeatRepository.Seat> locked = seats.lock(showtimeId, seatIds);
    if (locked.size() != seatIds.size()) {
      throw ApiException.unprocessable("SEAT_NOT_FOUND", "A seat does not belong to this showtime");
    }
    List<String> taken =
        locked.stream().filter(s -> !s.available()).map(SeatRepository.Seat::label).toList();
    if (!taken.isEmpty()) {
      metrics.seatConflict();
      throw ApiException.conflict("SEAT_TAKEN", "Already taken: " + String.join(", ", taken));
    }

    long total = locked.stream().mapToLong(SeatRepository.Seat::price).sum();
    Instant expiresAt =
        Instant.now().plus(properties.holdDuration()).truncatedTo(ChronoUnit.MILLIS);
    bookings.insert(id, userId, email, showtimeId, total, expiresAt);
    locked.forEach(seat -> bookings.insertSeat(id, seat));
    seats.hold(showtimeId, seatIds, id);
    Booking booking = get(userId, id);
    saga.start(booking);
    return booking;
  }

  /** Someone else's booking looks the same as one that does not exist. */
  Booking get(UUID userId, UUID id) {
    return bookings
        .find(id)
        .filter(b -> b.userId().equals(userId))
        .orElseThrow(() -> ApiException.notFound("BOOKING_NOT_FOUND", "Booking does not exist"));
  }

  List<Booking> list(UUID userId) {
    return bookings.findByUser(userId);
  }

  List<SeatRepository.Seat> seats(UUID showtimeId) {
    if (seats.showtimeStart(showtimeId).isEmpty()) {
      throw showtimeNotFound();
    }
    return seats.findAll(showtimeId);
  }

  private void requireOnSale(UUID showtimeId) {
    SeatRepository.Showtime showtime =
        seats.lockShowtimeForSale(showtimeId).orElseThrow(BookingService::showtimeNotFound);
    if (showtime.cancelled()) {
      throw ApiException.unprocessable("SHOWTIME_CANCELLED", "The showtime was cancelled");
    }
    if (!showtime.startsAt().isAfter(Instant.now())) {
      throw ApiException.unprocessable("SHOWTIME_STARTED", "The showtime has already started");
    }
  }

  private static ApiException showtimeNotFound() {
    return ApiException.notFound("SHOWTIME_NOT_FOUND", "Showtime does not exist");
  }

    public Collection<Object> searchByName(UUID uuid, String name) {
        return null;
    }
}
