package org.example.cinema.movie;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
class MovieApiIntegrationTests {

  @TestConfiguration
  static class Containers {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17-alpine");
    }
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void clean() {
    jdbc.sql("DELETE FROM movie").update();
  }

  @Test
  void adminCreatesAMovieThatAnyoneCanRead() throws Exception {
    String location = create("Mưa đỏ", "NOW_SHOWING", "DRAMA", "ACTION");

    mvc.perform(get(location))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Mưa đỏ"))
        .andExpect(jsonPath("$.durationMinutes").value(120))
        .andExpect(jsonPath("$.genres", contains("ACTION", "DRAMA")));
  }

  @Test
  void filtersAndPaginates() throws Exception {
    create("100% Love", "NOW_SHOWING", "ROMANCE");
    create("Love Story", "ENDED", "ROMANCE");
    create("Robot", "NOW_SHOWING", "SCI_FI");

    mvc.perform(get("/api/v1/movies").param("title", "LOVE").param("status", "NOW_SHOWING"))
        .andExpect(jsonPath("$.items[*].title", contains("100% Love")));
    mvc.perform(get("/api/v1/movies").param("title", "  robot "))
        .andExpect(jsonPath("$.items[*].title", contains("Robot")));
    mvc.perform(get("/api/v1/movies").param("title", "%"))
        .andExpect(jsonPath("$.items[*].title", contains("100% Love")));
    mvc.perform(get("/api/v1/movies").param("genre", "SCI_FI"))
        .andExpect(jsonPath("$.items[*].title", contains("Robot")));
    mvc.perform(get("/api/v1/movies").param("size", "2").param("page", "1"))
        .andExpect(jsonPath("$.total").value(3))
        .andExpect(jsonPath("$.items.length()").value(1));
  }

  @Test
  void updateReplacesGenres() throws Exception {
    String location = create("Robot", "COMING_SOON", "SCI_FI", "ACTION");

    mvc.perform(asAdmin(put(location), body("Robot 2", "NOW_SHOWING", "COMEDY")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("Robot 2"))
        .andExpect(jsonPath("$.genres", contains("COMEDY")));
  }

  @Test
  void rejectsBadInput() throws Exception {
    mvc.perform(asAdmin(post("/api/v1/movies"), body("", "NOW_SHOWING", "ACTION")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("title"));
    mvc.perform(asAdmin(post("/api/v1/movies"), body("X", "NOW_SHOWING", "NOPE")))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("UNKNOWN_GENRE"));
    mvc.perform(get("/api/v1/movies").param("size", "101"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    mvc.perform(get("/api/v1/movies").param("status", "NOPE")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/movies/not-a-uuid")).andExpect(status().isBadRequest());
  }

  @Test
  void keepsAPosterAndATrailer() throws Exception {
    String poster = "https://upload.wikimedia.org/wikipedia/commons/c/c5/Big_buck_bunny_poster.jpg";
    String trailer = "https://www.youtube.com/watch?v=aqz-KE-bpKQ";
    String location =
        mvc.perform(asAdmin(post("/api/v1/movies"), media("Bunny", poster, trailer)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.posterUrl").value(poster))
            .andExpect(jsonPath("$.trailerUrl").value(trailer))
            .andReturn()
            .getResponse()
            .getHeader("Location");

    // Short YouTube links are accepted too.
    mvc.perform(asAdmin(put(location), media("Bunny", poster, "https://youtu.be/aqz-KE-bpKQ")))
        .andExpect(jsonPath("$.trailerUrl").value("https://youtu.be/aqz-KE-bpKQ"));
    // A full replacement without them removes them.
    mvc.perform(asAdmin(put(location), body("Bunny", "NOW_SHOWING", "ANIMATION")))
        .andExpect(jsonPath("$.posterUrl").doesNotExist())
        .andExpect(jsonPath("$.trailerUrl").doesNotExist());
  }

  @Test
  void rejectsPostersAndTrailersItCannotShowSafely() throws Exception {
    for (String poster :
        List.of("http://example.com/a.jpg", "javascript:alert(1)", "https://x/a b.jpg")) {
      mvc.perform(asAdmin(post("/api/v1/movies"), media("X", poster, null)))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors[0].field").value("posterUrl"));
    }
    for (String trailer :
        List.of(
            "https://vimeo.com/1084537",
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com.evil.example/watch?v=aqz-KE-bpKQ")) {
      mvc.perform(asAdmin(post("/api/v1/movies"), media("X", null, trailer)))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.errors[0].field").value("trailerUrl"));
    }
  }

  @Test
  void unknownMovieIsNotFound() throws Exception {
    String path = "/api/v1/movies/" + UUID.randomUUID();
    mvc.perform(get(path))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("MOVIE_NOT_FOUND"));
    mvc.perform(asAdmin(put(path), body("X", "ENDED", "ACTION"))).andExpect(status().isNotFound());
  }

  @Test
  void onlyAdminsCanWrite() throws Exception {
    var request = body("X", "NOW_SHOWING", "ACTION");
    mvc.perform(post("/api/v1/movies").contentType(MediaType.APPLICATION_JSON).content(request))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/movies")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
        .andExpect(status().isForbidden());
  }

  @Test
  void listsSeededGenres() throws Exception {
    mvc.perform(get("/api/v1/genres"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].code").value("ACTION"));
  }

  private String create(String title, String status, String... genres) throws Exception {
    return mvc.perform(asAdmin(post("/api/v1/movies"), body(title, status, genres)))
        .andExpect(status().isCreated())
        .andExpect(header().exists("Location"))
        .andReturn()
        .getResponse()
        .getHeader("Location");
  }

  private static MockHttpServletRequestBuilder asAdmin(
      MockHttpServletRequestBuilder request, String body) {
    return request
        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }

  private static String media(String title, String poster, String trailer) {
    String body = body(title, "NOW_SHOWING", "ANIMATION").strip();
    return body.substring(0, body.length() - 1)
        + ", \"posterUrl\": %s, \"trailerUrl\": %s}".formatted(quoted(poster), quoted(trailer));
  }

  private static String quoted(String value) {
    return value == null ? "null" : "\"" + value + "\"";
  }

  private static String body(String title, String status, String... genres) {
    return """
    {"title": "%s", "description": "", "durationMinutes": 120, "ageRating": "T13",
     "releaseDate": "2026-12-01", "status": "%s", "genres": ["%s"]}
    """
        .formatted(title, status, String.join("\", \"", genres));
  }
}
