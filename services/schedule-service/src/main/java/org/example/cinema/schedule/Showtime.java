package org.example.cinema.schedule;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Prices are whole Vietnamese dong, by seat type. */
public record Showtime(
    UUID id,
    UUID movieId,
    String movieTitle,
    UUID cinemaId,
    String cinemaName,
    UUID roomId,
    String roomName,
    Instant startsAt,
    Instant endsAt,
    Status status,
    Map<String, Long> prices) {

  public enum Status {
    SCHEDULED,
    CANCELLED
  }
}
