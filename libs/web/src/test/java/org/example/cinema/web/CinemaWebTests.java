package org.example.cinema.web;

import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(
    properties = {
      "spring.config.import=classpath:cinema-web.yaml",
      "spring.application.name=web-test",
      "cinema.security.public-get=/public/**"
    })
@AutoConfigureMockMvc
class CinemaWebTests {

  @SpringBootApplication
  @Import(Endpoints.class)
  static class App {}

  record Body(@NotBlank String name) {}

  @RestController
  static class Endpoints {
    @GetMapping("/public/conflict")
    void conflict() {
      throw ApiException.conflict("SEAT_TAKEN", "Seat is taken");
    }

    @GetMapping("/public/boom")
    void boom() {
      throw new IllegalStateException("secret detail");
    }

    @PostMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    void admin(@Valid @RequestBody Body body) {}
  }

  @Autowired MockMvc mvc;

  @Test
  void returnsTheCallersCorrelationId() throws Exception {
    mvc.perform(get("/public/conflict").header(CorrelationId.HEADER, "demo-12345"))
        .andExpect(status().isConflict())
        .andExpect(header().string(CorrelationId.HEADER, "demo-12345"))
        .andExpect(jsonPath("$.code").value("SEAT_TAKEN"))
        .andExpect(jsonPath("$.correlationId").value("demo-12345"));
  }

  @Test
  void replacesAnUnsafeCorrelationId() throws Exception {
    mvc.perform(get("/public/conflict").header(CorrelationId.HEADER, "bad value; injected"))
        .andExpect(header().string(CorrelationId.HEADER, matchesPattern("[0-9a-f-]{36}")));
  }

  @Test
  void hidesDetailsOfUnexpectedErrors() throws Exception {
    mvc.perform(get("/public/boom"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(jsonPath("$.detail").value(not("secret detail")));
  }

  @Test
  void requiresATokenByDefault() throws Exception {
    mvc.perform(post("/admin").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"a\"}"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void forbidsTheWrongRole() throws Exception {
    mvc.perform(
            post("/admin")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\"}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void listsInvalidFields() throws Exception {
    mvc.perform(
            post("/admin")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.errors[0].field").value("name"));
  }
}
