package org.example.cinema.venue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.example.cinema.venue.Cinema.RoomSummary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CinemaRepository {

  private final JdbcClient jdbc;

  CinemaRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private record CinemaRow(UUID id, String name, String address, String city) {
    Cinema with(List<RoomSummary> rooms) {
      return new Cinema(id, name, address, city, rooms);
    }
  }

  private record RoomRow(UUID id, String name, UUID cinemaId, int seatCount) {}

  private record RoomHeader(UUID id, String name, UUID cinemaId, String cinemaName) {}

  List<Cinema> list(String city) {
    List<CinemaRow> cinemas =
        jdbc.sql(
                """
                SELECT id, name, address, city FROM cinema
                WHERE CAST(:city AS TEXT) IS NULL OR lower(city) = lower(:city) ORDER BY name
                """)
            .param("city", city)
            .query(CinemaRow.class)
            .list();
    if (cinemas.isEmpty()) {
      return List.of();
    }
    Map<UUID, List<RoomSummary>> rooms = rooms(cinemas.stream().map(CinemaRow::id).toList());
    return cinemas.stream().map(c -> c.with(rooms.getOrDefault(c.id(), List.of()))).toList();
  }

  Optional<Cinema> find(UUID id) {
    return jdbc.sql("SELECT id, name, address, city FROM cinema WHERE id = ?")
        .param(id)
        .query(CinemaRow.class)
        .optional()
        .map(c -> c.with(rooms(List.of(id)).getOrDefault(id, List.of())));
  }

  Optional<Room> findRoom(UUID id) {
    return jdbc.sql(
            """
            SELECT r.id, r.name, r.cinema_id, c.name AS cinema_name
            FROM room r JOIN cinema c ON c.id = r.cinema_id WHERE r.id = ?
            """)
        .param(id)
        .query(RoomHeader.class)
        .optional()
        .map(r -> new Room(r.id(), r.name(), r.cinemaId(), r.cinemaName(), seats(id)));
  }

  void insert(UUID id, CinemaRequest cinema) {
    jdbc.sql("INSERT INTO cinema (id, name, address, city) VALUES (?, ?, ?, ?)")
        .params(id, cinema.name().strip(), cinema.address().strip(), cinema.city().strip())
        .update();
  }

  boolean update(UUID id, CinemaRequest cinema) {
    return jdbc.sql("UPDATE cinema SET name = ?, address = ?, city = ? WHERE id = ?")
            .params(cinema.name().strip(), cinema.address().strip(), cinema.city().strip(), id)
            .update()
        == 1;
  }

  void insertRoom(UUID id, UUID cinemaId, RoomRequest room) {
    jdbc.sql("INSERT INTO room (id, cinema_id, name) VALUES (?, ?, ?)")
        .params(id, cinemaId, room.name().strip())
        .update();
    for (RoomRequest.Row row : room.rows()) {
      jdbc.sql(
              """
              INSERT INTO seat (room_id, row_label, number, type)
              SELECT :room, :label, n, :type FROM generate_series(1, :seats) n
              """)
          .param("room", id)
          .param("label", row.label())
          .param("type", row.type().name())
          .param("seats", row.seats())
          .update();
    }
  }

  private Map<UUID, List<RoomSummary>> rooms(List<UUID> cinemaIds) {
    List<RoomRow> rows =
        jdbc.sql(
                """
                SELECT r.id, r.name, r.cinema_id, count(s.id) AS seat_count
                FROM room r LEFT JOIN seat s ON s.room_id = r.id
                WHERE r.cinema_id IN (:ids) GROUP BY r.id ORDER BY r.name
                """)
            .param("ids", cinemaIds)
            .query(RoomRow.class)
            .list();
    return rows.stream()
        .collect(
            Collectors.groupingBy(
                RoomRow::cinemaId,
                Collectors.mapping(
                    r -> new RoomSummary(r.id(), r.name(), r.seatCount()), Collectors.toList())));
  }

  private List<Room.Seat> seats(UUID roomId) {
    return jdbc.sql(
            """
            SELECT id, row_label AS "row", number, type FROM seat
            WHERE room_id = ? ORDER BY row_label, number
            """)
        .param(roomId)
        .query(Room.Seat.class)
        .list();
  }
}
