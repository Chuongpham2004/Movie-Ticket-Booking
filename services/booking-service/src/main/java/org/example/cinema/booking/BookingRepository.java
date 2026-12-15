package org.example.cinema.booking;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.example.cinema.booking.Booking.SagaState;
import org.example.cinema.booking.Booking.Status;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BookingRepository {

  private static final String SELECT =
      """
      SELECT b.*, s.movie_title, s.cinema_name, s.room_name, s.starts_at
      FROM booking b JOIN showtime s ON s.id = b.showtime_id
      """;

  private final JdbcClient jdbc;

  BookingRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  record SavedRequest(String request, UUID bookingId) {}

  /**
   * Claims an idempotency key, waiting if another request with the same key is still running. Empty
   * when the key is new; otherwise what it was used for.
   */
  Optional<SavedRequest> claimKey(UUID userId, String key, String request, UUID bookingId) {
    int inserted =
        jdbc.sql(
                """
                INSERT INTO idempotency_key (user_id, key, request, booking_id)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """)
            .params(userId, key, request, bookingId)
            .update();
    if (inserted == 1) {
      return Optional.empty();
    }
    return jdbc.sql("SELECT request, booking_id FROM idempotency_key WHERE user_id = ? AND key = ?")
        .params(userId, key)
        .query(SavedRequest.class)
        .optional();
  }

  int deleteOldKeys() {
    return jdbc.sql("DELETE FROM idempotency_key WHERE created_at < now() - INTERVAL '1 day'")
        .update();
  }

  void insert(UUID id, UUID userId, String email, UUID showtimeId, long total, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO booking (id, user_id, user_email, showtime_id, status, saga_state,
                                 total_amount, expires_at)
            VALUES (?, ?, ?, ?, 'PENDING_PAYMENT', 'AWAITING_PAYMENT', ?, ?)
            """)
        .params(id, userId, email, showtimeId, total, expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  void insertSeat(UUID bookingId, SeatRepository.Seat seat) {
    jdbc.sql(
            "INSERT INTO booking_seat (booking_id, seat_id, label, type, price) VALUES (?, ?, ?, ?, ?)")
        .params(bookingId, seat.seatId(), seat.label(), seat.type(), seat.price())
        .update();
  }

  Optional<Booking> find(UUID id) {
    return withSeats(
            jdbc.sql(SELECT + "WHERE b.id = ?").param(id).query(BookingRepository::map).list())
        .stream()
        .findFirst();
  }

  List<Booking> findByUser(UUID userId) {
    return withSeats(
        jdbc.sql(SELECT + "WHERE b.user_id = ? ORDER BY b.created_at DESC LIMIT 50")
            .param(userId)
            .query(BookingRepository::map)
            .list());
  }

  /** Locks the booking, so payment results and expiry are handled one after the other. */
  Optional<Booking> lock(UUID id) {
    return withSeats(
            jdbc.sql(SELECT + "WHERE b.id = ? FOR UPDATE OF b")
                .param(id)
                .query(BookingRepository::map)
                .list())
        .stream()
        .findFirst();
  }

  Optional<UUID> lockNextExpired() {
    return jdbc.sql(
            """
            SELECT id FROM booking WHERE status = 'PENDING_PAYMENT' AND expires_at <= now()
            ORDER BY expires_at LIMIT 1 FOR UPDATE SKIP LOCKED
            """)
        .query(UUID.class)
        .optional();
  }

  /** Bookings of the showtime that still hold seats, locked in ID order. */
  List<UUID> lockActive(UUID showtimeId) {
    return jdbc.sql(
            """
            SELECT id FROM booking
            WHERE showtime_id = ? AND saga_state IN ('AWAITING_PAYMENT', 'COMPLETED')
            ORDER BY id FOR UPDATE
            """)
        .param(showtimeId)
        .query(UUID.class)
        .list();
  }

  void update(UUID id, Status status, SagaState sagaState) {
    jdbc.sql("UPDATE booking SET status = ?, saga_state = ?, updated_at = now() WHERE id = ?")
        .params(status.name(), sagaState.name(), id)
        .update();
  }

  void confirm(UUID id, String ticketCode) {
    jdbc.sql(
            """
            UPDATE booking SET status = 'CONFIRMED', saga_state = 'COMPLETED', ticket_code = ?,
                               updated_at = now()
            WHERE id = ?
            """)
        .params(ticketCode, id)
        .update();
  }

  private static Booking map(ResultSet rs, int row) throws SQLException {
    return new Booking(
        rs.getObject("id", UUID.class),
        rs.getObject("user_id", UUID.class),
        rs.getString("user_email"),
        rs.getObject("showtime_id", UUID.class),
        rs.getString("movie_title"),
        rs.getString("cinema_name"),
        rs.getString("room_name"),
        rs.getTimestamp("starts_at").toInstant(),
        Status.valueOf(rs.getString("status")),
        SagaState.valueOf(rs.getString("saga_state")),
        rs.getLong("total_amount"),
        rs.getString("ticket_code"),
        rs.getTimestamp("expires_at").toInstant(),
        rs.getTimestamp("created_at").toInstant(),
        List.of());
  }

  private record SeatRow(UUID bookingId, UUID seatId, String label, String type, long price) {}

  /** A second query after the first has finished, so one request never needs two connections. */
  private List<Booking> withSeats(List<Booking> bookings) {
    if (bookings.isEmpty()) {
      return bookings;
    }
    Map<UUID, List<Booking.Seat>> seats =
        jdbc
            .sql(
                """
                SELECT booking_id, seat_id, label, type, price FROM booking_seat
                WHERE booking_id IN (:ids) ORDER BY length(label), label
                """)
            .param("ids", bookings.stream().map(Booking::id).toList())
            .query(SeatRow.class)
            .list()
            .stream()
            .collect(
                Collectors.groupingBy(
                    SeatRow::bookingId,
                    Collectors.mapping(
                        s -> new Booking.Seat(s.seatId(), s.label(), s.type(), s.price()),
                        Collectors.toList())));
    return bookings.stream().map(b -> b.withSeats(seats.get(b.id()))).toList();
  }
}
