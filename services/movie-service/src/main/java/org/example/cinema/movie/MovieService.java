package org.example.cinema.movie;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.example.cinema.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MovieService {

  private final MovieRepository movies;

  MovieService(MovieRepository movies) {
    this.movies = movies;
  }

  Movie get(UUID id) {
    return movies.find(id).orElseThrow(MovieService::notFound);
  }

  MoviePage search(MovieStatus status, String title, String genre, int page, int size) {
    return movies.search(status, title == null ? null : title.strip(), genre, page, size);
  }

  List<Genre> genres() {
    return movies.genres();
  }

  @Transactional
  Movie create(MovieRequest request) {
    requireKnownGenres(request.genres());
    UUID id = UUID.randomUUID();
    movies.insert(id, request);
    return get(id);
  }

  @Transactional
  Movie update(UUID id, MovieRequest request) {
    requireKnownGenres(request.genres());
    if (!movies.update(id, request)) {
      throw notFound();
    }
    return get(id);
  }

  private void requireKnownGenres(Set<String> requested) {
    var unknown = new TreeSet<>(requested);
    unknown.removeAll(movies.existingGenres(requested));
    if (!unknown.isEmpty()) {
      throw ApiException.unprocessable("UNKNOWN_GENRE", "Unknown genres: " + unknown);
    }
  }

  private static ApiException notFound() {
    return ApiException.notFound("MOVIE_NOT_FOUND", "Movie does not exist");
  }
}
