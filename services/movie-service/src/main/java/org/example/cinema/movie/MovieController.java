package org.example.cinema.movie;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
class MovieController {

  private final MovieService movies;

  MovieController(MovieService movies) {
    this.movies = movies;
  }

  @GetMapping("/movies")
  MoviePage search(
      @RequestParam(required = false) MovieStatus status,
      @RequestParam(required = false) String title,
      @RequestParam(required = false) String genre,
      @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return movies.search(status, title, genre, page, size);
  }

  @GetMapping("/movies/{id}")
  Movie get(@PathVariable UUID id) {
    return movies.get(id);
  }

  @PostMapping("/movies")
  @PreAuthorize("hasRole('ADMIN')")
  ResponseEntity<Movie> create(@Valid @RequestBody MovieRequest request) {
    Movie movie = movies.create(request);
    return ResponseEntity.created(URI.create("/api/v1/movies/" + movie.id())).body(movie);
  }

  @PutMapping("/movies/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  Movie update(@PathVariable UUID id, @Valid @RequestBody MovieRequest request) {
    return movies.update(id, request);
  }

  @GetMapping("/genres")
  List<Genre> genres() {
    return movies.genres();
  }

  @GetMapping("/genres/demo")
  List<Genre> demo() {
    return movies.genres();
  }
}
