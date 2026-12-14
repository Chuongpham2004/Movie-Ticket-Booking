package org.example.cinema.venue;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
class CinemaApiIntegrationTests {

  private static final String ROWS =
      """
      [{"label":"B","seats":2,"type":"VIP"},{"label":"A","seats":11,"type":"STANDARD"}]
      """;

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
    jdbc.sql("TRUNCATE seat, room, cinema").update();
  }

  @Test
  void createsARoomWithAnOrderedSeatMap() throws Exception {
    String cinema = createCinema("CGV Vincom", "Hà Nội");
    String room = location(createRoom(cinema, "Room 1", ROWS).andExpect(status().isCreated()));

    mvc.perform(get(room))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cinemaName").value("CGV Vincom"))
        .andExpect(jsonPath("$.seats", hasSize(13)))
        .andExpect(jsonPath("$.seats[1].number").value(2))
        .andExpect(jsonPath("$.seats[12].row").value("B"))
        .andExpect(jsonPath("$.seats[12].type").value("VIP"));
    mvc.perform(get(cinema)).andExpect(jsonPath("$.rooms[0].seatCount").value(13));
  }

  @Test
  void listsCinemasByCity() throws Exception {
    createCinema("B", "Hà Nội");
    createCinema("A", "Hà Nội");
    createCinema("C", "Đà Nẵng");

    mvc.perform(get("/api/v1/cinemas").param("city", "hà nội"))
        .andExpect(jsonPath("$[*].name", contains("A", "B")));
    mvc.perform(get("/api/v1/cinemas")).andExpect(jsonPath("$", hasSize(3)));
    mvc.perform(get("/api/v1/cinemas").param("city", "Huế")).andExpect(jsonPath("$", hasSize(0)));
  }

  @Test
  void rejectsDuplicates() throws Exception {
    String cinema = createCinema("CGV", "Huế");
    admin(post("/api/v1/cinemas"), cinemaBody("CGV", "Huế"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CINEMA_NAME_TAKEN"));

    createRoom(cinema, "Room 1", ROWS).andExpect(status().isCreated());
    createRoom(cinema, "Room 1", ROWS)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("ROOM_NAME_TAKEN"));
    createRoom(
            cinema,
            "Room 2",
            """
            [{"label":"A","seats":2,"type":"VIP"},{"label":"A","seats":1,"type":"VIP"}]
            """)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("DUPLICATE_ROW"));
  }

  @Test
  void updatesACinema() throws Exception {
    String first = createCinema("Old", "Huế");
    createCinema("Other", "Huế");

    admin(put(first), cinemaBody("New", "Hà Nội"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("New"));
    admin(put(first), cinemaBody("Other", "Huế")).andExpect(status().isConflict());
    admin(put("/api/v1/cinemas/" + UUID.randomUUID()), cinemaBody("X", "Huế"))
        .andExpect(status().isNotFound());
  }

  @Test
  void validatesTheSeatMap() throws Exception {
    String cinema = createCinema("CGV", "Huế");
    createRoom(cinema, "Room 1", "[{\"label\":\"a1\",\"seats\":0,\"type\":\"VIP\"}]")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors", hasSize(2)));
    createRoom("/api/v1/cinemas/" + UUID.randomUUID(), "Room 1", ROWS)
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/rooms/" + UUID.randomUUID())).andExpect(status().isNotFound());
  }

  @Test
  void onlyAdminsCanWrite() throws Exception {
    mvc.perform(
            post("/api/v1/cinemas")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(cinemaBody("X", "Huế")))
        .andExpect(status().isForbidden());
  }

  private String createCinema(String name, String city) throws Exception {
    return location(
        admin(post("/api/v1/cinemas"), cinemaBody(name, city)).andExpect(status().isCreated()));
  }

  private ResultActions createRoom(String cinema, String name, String rows) throws Exception {
    return admin(post(cinema + "/rooms"), "{\"name\":\"%s\",\"rows\":%s}".formatted(name, rows));
  }

  private ResultActions admin(MockHttpServletRequestBuilder request, String body) throws Exception {
    return mvc.perform(
        request
            .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private static String cinemaBody(String name, String city) {
    return "{\"name\":\"%s\",\"address\":\"1 Main St\",\"city\":\"%s\"}".formatted(name, city);
  }

  private static String location(ResultActions result) {
    return result.andReturn().getResponse().getHeader("Location");
  }
}
