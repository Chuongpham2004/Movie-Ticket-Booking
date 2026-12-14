package org.example.cinema.schedule;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Payload of {@code showtime.created}, described in contracts/events/showtime.created.v1.json. */
record ShowtimeCreated(
    UUID showtimeId,
    UUID movieId,
    String movieTitle,
    UUID cinemaId,
    String cinemaName,
    UUID roomId,
    String roomName,
    Instant startsAt,
    Instant endsAt,
    List<Seat> seats) {

  static final String TYPE = "showtime.created";

  record Seat(UUID seatId, String row, int number, String type, long price) {}

  static ShowtimeCreated of(Showtime showtime, List<Catalog.Seat> seats) {
    return new ShowtimeCreated(
        showtime.id(),
        showtime.movieId(),
        showtime.movieTitle(),
        showtime.cinemaId(),
        showtime.cinemaName(),
        showtime.roomId(),
        showtime.roomName(),
        showtime.startsAt(),
        showtime.endsAt(),
        seats.stream()
            .map(s ->
                new Seat(s.id(), s.row(), s.number(), s.type(), showtime.prices().get(s.type())))
            .toList());
  }
}
