package org.example.cinema.payment;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PaymentRepository {

  private final JdbcClient jdbc;

  PaymentRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  void insert(UUID bookingId, UUID userId, long amount, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO payment (id, booking_id, user_id, amount, status, expires_at)
            VALUES (?, ?, ?, ?, 'PENDING', ?) ON CONFLICT (booking_id) DO NOTHING
            """)
        .params(UUID.randomUUID(), bookingId, userId, amount, expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  Optional<Payment> find(UUID bookingId) {
    return jdbc.sql("SELECT * FROM payment WHERE booking_id = ?")
        .param(bookingId)
        .query(PaymentRepository::map)
        .optional();
  }

  /** Locks the row, so confirming, cancelling and refunding happen one after the other. */
  Optional<Payment> lock(UUID bookingId) {
    return jdbc.sql("SELECT * FROM payment WHERE booking_id = ? FOR UPDATE")
        .param(bookingId)
        .query(PaymentRepository::map)
        .optional();
  }

  void updateStatus(UUID id, Payment.Status status) {
    jdbc.sql("UPDATE payment SET status = ?, updated_at = now() WHERE id = ?")
        .params(status.name(), id)
        .update();
  }

  private static Payment map(ResultSet rs, int row) throws SQLException {
    return new Payment(
        rs.getObject("id", UUID.class),
        rs.getObject("booking_id", UUID.class),
        rs.getObject("user_id", UUID.class),
        rs.getLong("amount"),
        Payment.Status.valueOf(rs.getString("status")),
        rs.getTimestamp("expires_at").toInstant());
  }
}
