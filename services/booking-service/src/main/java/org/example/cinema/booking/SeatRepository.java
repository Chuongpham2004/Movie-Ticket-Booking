package org.example.cinema.booking;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Seats on sale. Everything that changes several seats locks them in seat_id order first, so two
 * transactions touching the same seats wait for each other instead of deadlocking.
 */
@Repository
class SeatRepository {

  private final JdbcClient jdbc;

  SeatRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  record Seat(UUID seatId, String rowLabel, int number, String type, long price, String status) {
    String label() {
      return rowLabel + number;
    }

    boolean available() {
      return status.equals("AVAILABLE");
    }
  }

  void insertShowtime(Events.ShowtimeCreated showtime) {
    jdbc.sql(
            """
            INSERT INTO showtime (id, movie_title, cinema_name, room_name, starts_at)
            VALUES (?, ?, ?, ?, ?)
            """)
        .params(
            showtime.showtimeId(),
            showtime.movieTitle(),
            showtime.cinemaName(),
            showtime.roomName(),
            showtime.startsAt().atOffset(ZoneOffset.UTC))
        .update();
    for (var seat : showtime.seats()) {
      jdbc.sql(
              """
              INSERT INTO showtime_seat (showtime_id, seat_id, row_label, number, type, price)
              VALUES (?, ?, ?, ?, ?, ?)
              """)
          .params(
              showtime.showtimeId(),
              seat.seatId(),
              seat.row(),
              seat.number(),
              seat.type(),
              seat.price())
          .update();
    }
  }

  record Showtime(Instant startsAt, boolean cancelled) {}

  /**
   * Reads a showtime and keeps it from being cancelled until the transaction ends, so a booking is
   * either made before the cancellation, and undone by it, or refused.
   */
  Optional<Showtime> lockShowtimeForSale(UUID showtimeId) {
    return jdbc.sql("SELECT starts_at, cancelled FROM showtime WHERE id = ? FOR SHARE")
        .param(showtimeId)
        .query((rs, row) -> new Showtime(rs.getTimestamp(1).toInstant(), rs.getBoolean(2)))
        .optional();
  }

  /** Marks the showtime cancelled and waits for bookings still being made. False if unknown. */
  boolean cancelShowtime(UUID showtimeId) {
    return jdbc.sql("UPDATE showtime SET cancelled = true WHERE id = ?").param(showtimeId).update()
        == 1;
  }

  Optional<Instant> showtimeStart(UUID showtimeId) {
    return jdbc.sql("SELECT starts_at FROM showtime WHERE id = ?")
        .param(showtimeId)
        .query((rs, row) -> rs.getTimestamp(1).toInstant())
        .optional();
  }

  List<Seat> findAll(UUID showtimeId) {
    return jdbc.sql(
            """
            SELECT seat_id, row_label, number, type, price, status FROM showtime_seat
            WHERE showtime_id = ? ORDER BY row_label, number
            """)
        .param(showtimeId)
        .query(Seat.class)
        .list();
  }

  List<Seat> lock(UUID showtimeId, Collection<UUID> seatIds) {
    return jdbc.sql(
            """
            SELECT seat_id, row_label, number, type, price, status FROM showtime_seat
            WHERE showtime_id = :showtime AND seat_id IN (:seats)
            ORDER BY seat_id FOR UPDATE
            """)
        .param("showtime", showtimeId)
        .param("seats", seatIds)
        .query(Seat.class)
        .list();
  }

  void hold(UUID showtimeId, Collection<UUID> seatIds, UUID bookingId) {
    jdbc.sql(
            """
            UPDATE showtime_seat SET status = 'HELD', booking_id = :booking
            WHERE showtime_id = :showtime AND seat_id IN (:seats)
            """)
        .param("booking", bookingId)
        .param("showtime", showtimeId)
        .param("seats", seatIds)
        .update();
  }

  void markBooked(UUID bookingId) {
    lockByBooking(bookingId);
    jdbc.sql("UPDATE showtime_seat SET status = 'BOOKED' WHERE booking_id = ?")
        .param(bookingId)
        .update();
  }

  void release(UUID bookingId) {
    lockByBooking(bookingId);
    jdbc.sql(
            "UPDATE showtime_seat SET status = 'AVAILABLE', booking_id = NULL WHERE booking_id = ?")
        .param(bookingId)
        .update();
  }

  private void lockByBooking(UUID bookingId) {
    jdbc.sql("SELECT seat_id FROM showtime_seat WHERE booking_id = ? ORDER BY seat_id FOR UPDATE")
        .param(bookingId)
        .query(UUID.class)
        .list();
  }
}
