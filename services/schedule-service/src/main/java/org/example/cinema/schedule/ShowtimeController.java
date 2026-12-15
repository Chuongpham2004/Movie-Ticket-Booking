package org.example.cinema.schedule;

import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/showtimes")
class ShowtimeController {

  private final ShowtimeService showtimes;

  ShowtimeController(ShowtimeService showtimes) {
    this.showtimes = showtimes;
  }

  @GetMapping
  List<Showtime> search(
      @RequestParam(required = false) UUID movieId,
      @RequestParam(required = false) UUID cinemaId,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(defaultValue = "false") boolean includeCancelled) {
    return showtimes.search(movieId, cinemaId, date, includeCancelled);
  }

  @GetMapping("/{id}")
  Showtime get(@PathVariable UUID id) {
    return showtimes.get(id);
  }

  @PostMapping
  @PreAuthorize("hasRole('ADMIN')")
  ResponseEntity<Showtime> create(@Valid @RequestBody ShowtimeRequest request) {
    Showtime showtime = showtimes.create(request);
    return ResponseEntity.created(URI.create("/api/v1/showtimes/" + showtime.id())).body(showtime);
  }

  /** Stops the sale and starts refunding everyone who paid; repeating it changes nothing. */
  @PostMapping("/{id}/cancel")
  @PreAuthorize("hasRole('ADMIN')")
  Showtime cancel(@PathVariable UUID id) {
    return showtimes.cancel(id);
  }
}
