package org.example.cinema.venue;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class CinemaController {

  private final CinemaService cinemas;

  CinemaController(CinemaService cinemas) {
    this.cinemas = cinemas;
  }

  @GetMapping("/cinemas")
  List<Cinema> list(@RequestParam(required = false) String city) {
    return cinemas.list(city);
  }

  @GetMapping("/cinemas/{id}")
  Cinema get(@PathVariable UUID id) {
    return cinemas.get(id);
  }

  @GetMapping("/rooms/{id}")
  Room getRoom(@PathVariable UUID id) {
    return cinemas.getRoom(id);
  }

  @PostMapping("/cinemas")
  @PreAuthorize("hasRole('ADMIN')")
  ResponseEntity<Cinema> create(@Valid @RequestBody CinemaRequest request) {
    Cinema cinema = cinemas.create(request);
    return ResponseEntity.created(URI.create("/api/v1/cinemas/" + cinema.id())).body(cinema);
  }

  @PutMapping("/cinemas/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  Cinema update(@PathVariable UUID id, @Valid @RequestBody CinemaRequest request) {
    return cinemas.update(id, request);
  }

  @PostMapping("/cinemas/{id}/rooms")
  @PreAuthorize("hasRole('ADMIN')")
  ResponseEntity<Room> createRoom(@PathVariable UUID id, @Valid @RequestBody RoomRequest request) {
    Room room = cinemas.createRoom(id, request);
    return ResponseEntity.created(URI.create("/api/v1/rooms/" + room.id())).body(room);
  }
}
