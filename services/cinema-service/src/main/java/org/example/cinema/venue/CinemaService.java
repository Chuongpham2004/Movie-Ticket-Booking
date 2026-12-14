package org.example.cinema.venue;

import java.util.List;
import java.util.UUID;
import org.example.cinema.web.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CinemaService {

  private final CinemaRepository cinemas;

  CinemaService(CinemaRepository cinemas) {
    this.cinemas = cinemas;
  }

  List<Cinema> list(String city) {
    return cinemas.list(city);
  }

  Cinema get(UUID id) {
    return cinemas.find(id).orElseThrow(CinemaService::cinemaNotFound);
  }

  Room getRoom(UUID id) {
    return cinemas
        .findRoom(id)
        .orElseThrow(() -> ApiException.notFound("ROOM_NOT_FOUND", "Room does not exist"));
  }

  @Transactional
  Cinema create(CinemaRequest request) {
    UUID id = UUID.randomUUID();
    try {
      cinemas.insert(id, request);
    } catch (DuplicateKeyException ex) {
      throw cinemaNameTaken();
    }
    return get(id);
  }

  @Transactional
  Cinema update(UUID id, CinemaRequest request) {
    try {
      if (!cinemas.update(id, request)) {
        throw cinemaNotFound();
      }
    } catch (DuplicateKeyException ex) {
      throw cinemaNameTaken();
    }
    return get(id);
  }

  /** The seat map cannot change afterwards: showtimes already on sale hold a copy of it. */
  @Transactional
  Room createRoom(UUID cinemaId, RoomRequest request) {
    long labels = request.rows().stream().map(RoomRequest.Row::label).distinct().count();
    if (labels != request.rows().size()) {
      throw ApiException.unprocessable("DUPLICATE_ROW", "Each row label can be used once");
    }
    get(cinemaId);
    UUID id = UUID.randomUUID();
    try {
      cinemas.insertRoom(id, cinemaId, request);
    } catch (DuplicateKeyException ex) {
      throw ApiException.conflict("ROOM_NAME_TAKEN", "The cinema already has a room of this name");
    }
    return getRoom(id);
  }

  private static ApiException cinemaNotFound() {
    return ApiException.notFound("CINEMA_NOT_FOUND", "Cinema does not exist");
  }

  private static ApiException cinemaNameTaken() {
    return ApiException.conflict("CINEMA_NAME_TAKEN", "Another cinema has this name");
  }
}
