package org.example.cinema.movie;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class MovieRepository {

  private static final String SELECT =
      """
      SELECT m.*, ARRAY(SELECT mg.genre_code FROM movie_genre mg
                        WHERE mg.movie_id = m.id ORDER BY mg.genre_code) AS genres
      FROM movie m
      """;

  private static final String FILTER =
      """
      WHERE (CAST(:status AS TEXT) IS NULL OR m.status = :status)
        AND (CAST(:title AS TEXT) IS NULL OR position(lower(:title) IN lower(m.title)) > 0)
        AND (CAST(:genre AS TEXT) IS NULL OR EXISTS (
              SELECT 1 FROM movie_genre f WHERE f.movie_id = m.id AND f.genre_code = :genre))
      """;

  private final JdbcClient jdbc;

  MovieRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  Optional<Movie> find(UUID id) {
    return jdbc.sql(SELECT + "WHERE m.id = ?").param(id).query(MovieRepository::map).optional();
  }

  MoviePage search(MovieStatus status, String title, String genre, int page, int size) {
    Map<String, Object> filter = new HashMap<>();
    filter.put("status", status == null ? null : status.name());
    filter.put("title", title);
    filter.put("genre", genre);
    long total =
        jdbc.sql("SELECT count(*) FROM movie m " + FILTER)
            .params(filter)
            .query(Long.class)
            .single();
    List<Movie> items =
        jdbc.sql(SELECT + FILTER + "ORDER BY m.release_date DESC, m.id LIMIT :size OFFSET :offset")
            .params(filter)
            .param("size", size)
            .param("offset", (long) page * size)
            .query(MovieRepository::map)
            .list();
    return new MoviePage(items, page, size, total);
  }

  void insert(UUID id, MovieRequest movie) {
    write(
        """
        INSERT INTO movie (id, title, description, duration_minutes, age_rating, release_date, status,
                           poster_url, trailer_url)
        VALUES (:id, :title, :description, :duration, :rating, :released, :status, :poster, :trailer)
        """,
        id,
        movie);
    insertGenres(id, movie.genres());
  }

  boolean update(UUID id, MovieRequest movie) {
    int updated =
        write(
            """
            UPDATE movie SET title = :title, description = :description,
                duration_minutes = :duration, age_rating = :rating, release_date = :released,
                status = :status, poster_url = :poster, trailer_url = :trailer, updated_at = now()
            WHERE id = :id
            """,
            id,
            movie);
    if (updated == 0) {
      return false;
    }
    jdbc.sql("DELETE FROM movie_genre WHERE movie_id = ?").param(id).update();
    insertGenres(id, movie.genres());
    return true;
  }

  List<Genre> genres() {
    return jdbc.sql("SELECT code, name FROM genre ORDER BY code").query(Genre.class).list();
  }

  Set<String> existingGenres(Collection<String> codes) {
    return jdbc.sql("SELECT code FROM genre WHERE code IN (:codes)")
        .param("codes", codes)
        .query(String.class)
        .set();
  }

  private int write(String sql, UUID id, MovieRequest movie) {
    return jdbc.sql(sql)
        .param("id", id)
        .param("title", movie.title().strip())
        .param("description", movie.description())
        .param("duration", movie.durationMinutes())
        .param("rating", movie.ageRating().name())
        .param("released", movie.releaseDate())
        .param("status", movie.status().name())
        .param("poster", blankToNull(movie.posterUrl()))
        .param("trailer", blankToNull(movie.trailerUrl()))
        .update();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }

  private void insertGenres(UUID id, Set<String> codes) {
    jdbc.sql(
            """
            INSERT INTO movie_genre (movie_id, genre_code)
            SELECT :id, code FROM genre WHERE code IN (:codes)
            """)
        .param("id", id)
        .param("codes", codes)
        .update();
  }

  private static Movie map(ResultSet rs, int row) throws SQLException {
    return new Movie(
        rs.getObject("id", UUID.class),
        rs.getString("title"),
        rs.getString("description"),
        rs.getInt("duration_minutes"),
        AgeRating.valueOf(rs.getString("age_rating")),
        rs.getObject("release_date", LocalDate.class),
        MovieStatus.valueOf(rs.getString("status")),
        List.of((String[]) rs.getArray("genres").getArray()),
        rs.getString("poster_url"),
        rs.getString("trailer_url"));
  }
}
