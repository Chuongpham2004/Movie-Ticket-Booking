package org.example.cinema.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ShowtimeRepository {

  private static final String SELECT =
      """
      SELECT s.*,
             ARRAY(SELECT p.seat_type FROM showtime_price p
                   WHERE p.showtime_id = s.id ORDER BY p.seat_type) AS seat_types,
             ARRAY(SELECT p.amount FROM showtime_price p
                   WHERE p.showtime_id = s.id ORDER BY p.seat_type) AS amounts
      FROM showtime s
      """;

  private static final String SEARCH =
      """
      WHERE (s.status = 'SCHEDULED' OR :cancelled) AND s.starts_at >= :from AND s.starts_at < :to
        AND (CAST(:movie AS UUID) IS NULL OR s.movie_id = :movie)
        AND (CAST(:cinema AS UUID) IS NULL OR s.cinema_id = :cinema)
      ORDER BY s.starts_at, s.id
      """;

  private final JdbcClient jdbc;

  ShowtimeRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  Optional<Showtime> find(UUID id) {
    return jdbc.sql(SELECT + "WHERE s.id = ?").param(id).query(ShowtimeRepository::map).optional();
  }

  /** Locks the row, so two cancellations of one showtime happen one after the other. */
  Optional<Showtime> lock(UUID id) {
    return jdbc.sql(SELECT + "WHERE s.id = ? FOR UPDATE OF s")
        .param(id)
        .query(ShowtimeRepository::map)
        .optional();
  }

  void cancel(UUID id) {
    jdbc.sql("UPDATE showtime SET status = 'CANCELLED' WHERE id = ?").param(id).update();
  }

  List<Showtime> search(
      UUID movieId, UUID cinemaId, Instant from, Instant to, boolean includeCancelled) {
    return jdbc.sql(SELECT + SEARCH)
        .param("cancelled", includeCancelled)
        .param("from", utc(from))
        .param("to", utc(to))
        .param("movie", movieId)
        .param("cinema", cinemaId)
        .query(ShowtimeRepository::map)
        .list();
  }

  void insert(Showtime showtime, Instant roomFreeAt) {
    jdbc.sql(
            """
            INSERT INTO showtime (id, movie_id, movie_title, cinema_id, cinema_name, room_id,
                                  room_name, starts_at, ends_at, room_free_at, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """)
        .params(
            showtime.id(),
            showtime.movieId(),
            showtime.movieTitle(),
            showtime.cinemaId(),
            showtime.cinemaName(),
            showtime.roomId(),
            showtime.roomName(),
            utc(showtime.startsAt()),
            utc(showtime.endsAt()),
            utc(roomFreeAt),
            showtime.status().name())
        .update();
    showtime.prices().forEach((type, amount) -> insertPrice(showtime.id(), type, amount));
  }

  private void insertPrice(UUID showtimeId, String seatType, long amount) {
    jdbc.sql("INSERT INTO showtime_price (showtime_id, seat_type, amount) VALUES (?, ?, ?)")
        .params(showtimeId, seatType, amount)
        .update();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }

  private static Showtime map(ResultSet rs, int row) throws SQLException {
    var types = (String[]) rs.getArray("seat_types").getArray();
    var amounts = (Long[]) rs.getArray("amounts").getArray();
    Map<String, Long> prices = new TreeMap<>();
    for (int i = 0; i < types.length; i++) {
      prices.put(types[i], amounts[i]);
    }
    return new Showtime(
        rs.getObject("id", UUID.class),
        rs.getObject("movie_id", UUID.class),
        rs.getString("movie_title"),
        rs.getObject("cinema_id", UUID.class),
        rs.getString("cinema_name"),
        rs.getObject("room_id", UUID.class),
        rs.getString("room_name"),
        rs.getObject("starts_at", OffsetDateTime.class).toInstant(),
        rs.getObject("ends_at", OffsetDateTime.class).toInstant(),
        Showtime.Status.valueOf(rs.getString("status")),
        prices);
  }
}
