package org.example.cinema.venue;

import java.util.List;
import java.util.UUID;

/** A cinema with a summary of its rooms. */
public record Cinema(UUID id, String name, String address, String city, List<RoomSummary> rooms) {

  public record RoomSummary(UUID id, String name, int seatCount) {}
}
