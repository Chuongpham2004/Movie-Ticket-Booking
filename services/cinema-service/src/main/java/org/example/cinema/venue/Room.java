package org.example.cinema.venue;

import java.util.List;
import java.util.UUID;

/** A room with its full seat map, ordered by row and number. */
public record Room(UUID id, String name, UUID cinemaId, String cinemaName, List<Seat> seats) {

  public record Seat(UUID id, String row, int number, SeatType type) {}
}
