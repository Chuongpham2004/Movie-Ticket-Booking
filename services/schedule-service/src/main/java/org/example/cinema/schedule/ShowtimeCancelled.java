package org.example.cinema.schedule;

import java.util.UUID;

/**
 * Payload of {@code showtime.cancelled}, described in contracts/events/showtime.cancelled.v1.json.
 */
record ShowtimeCancelled(UUID showtimeId) {

  static final String TYPE = "showtime.cancelled";
}
