package org.example.cinema.schedule;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.example.cinema.messaging.Outbox;
import org.example.cinema.web.ApiException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class ShowtimeService {

  private final ShowtimeRepository showtimes;
  private final Catalog catalog;
  private final Outbox outbox;
  private final ScheduleProperties properties;
  private final TransactionTemplate transaction;

  ShowtimeService(
      ShowtimeRepository showtimes,
      Catalog catalog,
      Outbox outbox,
      ScheduleProperties properties,
      PlatformTransactionManager transactions) {
    this.showtimes = showtimes;
    this.catalog = catalog;
    this.outbox = outbox;
    this.properties = properties;
    this.transaction = new TransactionTemplate(transactions);
  }

  Showtime get(UUID id) {
    return showtimes
        .find(id)
        .orElseThrow(() -> ApiException.notFound("SHOWTIME_NOT_FOUND", "Showtime does not exist"));
  }

  /** Showtimes starting on the given day in the cinemas' time zone; today by default. */
  List<Showtime> search(UUID movieId, UUID cinemaId, LocalDate date, boolean includeCancelled) {
    LocalDate day = date == null ? LocalDate.now(properties.timeZone()) : date;
    return showtimes.search(
        movieId,
        cinemaId,
        day.atStartOfDay(properties.timeZone()).toInstant(),
        day.plusDays(1).atStartOfDay(properties.timeZone()).toInstant(),
        includeCancelled);
  }

  /**
   * Cancels a showtime that has not started. booking-service frees its seats and refunds every paid
   * booking when it receives the event. The room becomes free for another showtime at once.
   */
  Showtime cancel(UUID id) {
    return transaction.execute(status -> {
      Showtime showtime =
          showtimes
              .lock(id)
              .orElseThrow(
                  () -> ApiException.notFound("SHOWTIME_NOT_FOUND", "Showtime does not exist"));
      if (showtime.status() == Showtime.Status.CANCELLED) {
        return showtime;
      }
      if (!showtime.startsAt().isAfter(Instant.now())) {
        throw ApiException.unprocessable(
            "SHOWTIME_STARTED", "A showtime that has started cannot be cancelled");
      }
      showtimes.cancel(id);
      outbox.add(ShowtimeCancelled.TYPE, id, new ShowtimeCancelled(id));
      return get(id);
    });
  }

  /** Calls the other services before opening the transaction, so no connection waits on them. */
  Showtime create(ShowtimeRequest request) {
    Catalog.Movie movie = catalog.movie(request.movieId());
    if (movie.status().equals("ENDED")) {
      throw ApiException.unprocessable("MOVIE_ENDED", "The movie is no longer shown");
    }
    Catalog.Room room = catalog.room(request.roomId());
    Map<String, Long> prices = pricesFor(room, request.prices());

    Instant startsAt = request.startsAt().truncatedTo(ChronoUnit.SECONDS);
    Instant endsAt = startsAt.plus(Duration.ofMinutes(movie.durationMinutes()));
    var showtime =
        new Showtime(
            UUID.randomUUID(),
            movie.id(),
            movie.title(),
            room.cinemaId(),
            room.cinemaName(),
            room.id(),
            room.name(),
            startsAt,
            endsAt,
            Showtime.Status.SCHEDULED,
            prices);
    try {
      transaction.executeWithoutResult(status -> {
        showtimes.insert(showtime, endsAt.plus(properties.cleaningTime()));
        outbox.add(ShowtimeCreated.TYPE, showtime.id(), ShowtimeCreated.of(showtime, room.seats()));
      });
    } catch (DataIntegrityViolationException ex) {
      if (String.valueOf(ex.getMessage()).contains("showtime_room_free")) {
        throw ApiException.conflict("ROOM_OCCUPIED", "The room is in use at that time");
      }
      throw ex;
    }
    return showtime;
  }

  private static Map<String, Long> pricesFor(Catalog.Room room, Map<String, Long> requested) {
    Set<String> types =
        room.seats().stream()
            .map(Catalog.Seat::type)
            .collect(Collectors.toCollection(TreeSet::new));
    if (!types.equals(requested.keySet())) {
      throw ApiException.unprocessable(
          "PRICES_MISMATCH", "Give one price for each seat type of the room: " + types);
    }
    return new TreeMap<>(requested);
  }
}
