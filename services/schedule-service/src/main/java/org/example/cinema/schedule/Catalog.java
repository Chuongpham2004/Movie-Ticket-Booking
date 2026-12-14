package org.example.cinema.schedule;

import java.util.List;
import java.util.UUID;
import org.example.cinema.web.ApiException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** The parts of movie-service and cinema-service that scheduling needs. */
@Component
class Catalog {

  private final UpstreamClient movies;
  private final UpstreamClient cinemas;

  Catalog(RestClient.Builder builder, ScheduleProperties properties) {
    this.movies = new UpstreamClient("movie-service", properties.movieServiceUrl(), builder);
    this.cinemas = new UpstreamClient("cinema-service", properties.cinemaServiceUrl(), builder);
  }

  record Movie(UUID id, String title, int durationMinutes, String status) {}

  record Seat(UUID id, String row, int number, String type) {}

  record Room(UUID id, String name, UUID cinemaId, String cinemaName, List<Seat> seats) {}

  Movie movie(UUID id) {
    return movies
        .get("/api/v1/movies/{id}", id, Movie.class)
        .orElseThrow(() -> ApiException.unprocessable("MOVIE_NOT_FOUND", "Movie does not exist"));
  }

  Room room(UUID id) {
    return cinemas
        .get("/api/v1/rooms/{id}", id, Room.class)
        .orElseThrow(() -> ApiException.unprocessable("ROOM_NOT_FOUND", "Room does not exist"));
  }
}
