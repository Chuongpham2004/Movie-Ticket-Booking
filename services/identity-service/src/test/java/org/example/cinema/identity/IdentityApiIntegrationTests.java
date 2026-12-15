package org.example.cinema.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest(
    properties = {
      "identity.admin-email=Admin@Example.com",
      "identity.admin-password=admin-password"
    })
@AutoConfigureMockMvc
class IdentityApiIntegrationTests {

  @TestConfiguration
  static class Containers {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17-alpine");
    }
  }

  @DynamicPropertySource
  static void signingKey(DynamicPropertyRegistry registry) throws Exception {
    var generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    byte[] key = generator.generateKeyPair().getPrivate().getEncoded();
    registry.add("identity.private-key", () -> Base64.getEncoder().encodeToString(key));
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper json;

  @BeforeEach
  void registerUser() throws Exception {
    jdbc.sql("DELETE FROM app_user WHERE role = 'USER'").update();
    register("An@Example.com", "secret-password").andExpect(status().isCreated());
  }

  @Test
  void withoutASecretThereIsNoCaptcha() throws Exception {
    mvc.perform(get("/api/v1/auth/captcha"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.siteKey").doesNotExist());
  }

  @Test
  void aUserLogsInAndReadsTheirProfile() throws Exception {
    JsonNode tokens = login("an@example.com", "secret-password");

    me(tokens)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("an@example.com"))
        .andExpect(jsonPath("$.role").value("USER"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
  }

  @Test
  void theConfiguredAdministratorHasTheAdminRole() throws Exception {
    me(login("admin@example.com", "admin-password")).andExpect(jsonPath("$.role").value("ADMIN"));
  }

  @Test
  void rejectsADuplicateEmailInAnyCase() throws Exception {
    register("AN@example.com", "another-password")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
  }

  @Test
  void nobodyCanRegisterAsAdmin() throws Exception {
    send(
            "/api/v1/auth/register",
            """
            {"email":"x@example.com","password":"secret-password","fullName":"X","role":"ADMIN"}
            """)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.role").value("USER"));
  }

  @Test
  void givesTheSameAnswerForAWrongPasswordAndAnUnknownEmail() throws Exception {
    for (String email : new String[] {"an@example.com", "nobody@example.com"}) {
      send(
              "/api/v1/auth/login",
              "{\"email\":\"%s\",\"password\":\"wrong-password\"}".formatted(email))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }
  }

  @Test
  void rejectsAPasswordBcryptWouldTruncate() throws Exception {
    register("long@example.com", "ắ".repeat(30))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
  }

  @Test
  void refreshGivesAWorkingNewPair() throws Exception {
    JsonNode first = login("an@example.com", "secret-password");
    JsonNode second = body(refresh(first).andExpect(status().isOk()));

    assertThat(refreshToken(second)).isNotEqualTo(refreshToken(first));
    me(second).andExpect(status().isOk());
  }

  @Test
  void reusingARefreshTokenRevokesTheWholeFamilyOnly() throws Exception {
    JsonNode otherDevice = login("an@example.com", "secret-password");
    JsonNode stolen = login("an@example.com", "secret-password");
    JsonNode rotated = body(refresh(stolen));

    refresh(stolen)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    refresh(rotated).andExpect(status().isUnauthorized());
    refresh(otherDevice).andExpect(status().isOk());
  }

  @Test
  void logoutRevokesTheRefreshToken() throws Exception {
    JsonNode tokens = login("an@example.com", "secret-password");
    send("/api/v1/auth/logout", json.writeValueAsString(tokens)).andExpect(status().isNoContent());
    refresh(tokens).andExpect(status().isUnauthorized());
  }

  @Test
  void publishesOnlyThePublicKey() throws Exception {
    mvc.perform(get("/internal/jwks"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
        .andExpect(jsonPath("$.keys[0].n").exists())
        .andExpect(jsonPath("$.keys[0].d").doesNotExist());
  }

  @Test
  void anAdministratorGetsACookieThatOpensMonitoring() throws Exception {
    var response =
        mvc.perform(
                post("/api/v1/users/me/monitoring-session")
                    .header(
                        HttpHeaders.AUTHORIZATION,
                        bearer(login("admin@example.com", "admin-password")))
                    .header("X-Forwarded-Proto", "https"))
            .andExpect(status().isNoContent())
            .andReturn()
            .getResponse();
    String cookie = response.getHeader(HttpHeaders.SET_COOKIE);
    assertThat(cookie)
        .contains("Path=/grafana/", "HttpOnly", "Secure", "SameSite=Strict", "Max-Age=");
    String value = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));

    access(value).andExpect(status().isNoContent());
    int middle = value.length() - 20;
    char changed = value.charAt(middle) == 'A' ? 'B' : 'A';
    String forged = value.substring(0, middle) + changed + value.substring(middle + 1);
    access(forged).andExpect(status().isUnauthorized());
    mvc.perform(get("/internal/monitoring-access")).andExpect(status().isUnauthorized());
  }

  @Test
  void aCustomerCannotOpenMonitoring() throws Exception {
    JsonNode tokens = login("an@example.com", "secret-password");
    mvc.perform(
            post("/api/v1/users/me/monitoring-session")
                .header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
        .andExpect(status().isForbidden());
    access(tokens.get("accessToken").asString()).andExpect(status().isUnauthorized());
  }

  private ResultActions access(String cookie) throws Exception {
    return mvc.perform(
        get("/internal/monitoring-access").cookie(new Cookie(MonitoringAccess.COOKIE, cookie)));
  }

  private static String bearer(JsonNode tokens) {
    return "Bearer " + tokens.get("accessToken").asString();
  }

  @Test
  void rejectsATamperedToken() throws Exception {
    String token = login("an@example.com", "secret-password").get("accessToken").asString();
    String[] parts = token.split("\\.");
    String claims =
        new String(Base64.getUrlDecoder().decode(parts[1])).replace("\"USER\"", "\"ADMIN\"");
    String forged =
        parts[0]
            + "."
            + Base64.getUrlEncoder().withoutPadding().encodeToString(claims.getBytes())
            + "."
            + parts[2];
    mvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + forged))
        .andExpect(status().isUnauthorized());
  }

  private ResultActions register(String email, String password) throws Exception {
    return send(
        "/api/v1/auth/register",
        "{\"email\":\"%s\",\"password\":\"%s\",\"fullName\":\"An\"}".formatted(email, password));
  }

  private JsonNode login(String email, String password) throws Exception {
    return body(
        send(
                "/api/v1/auth/login",
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password))
            .andExpect(status().isOk()));
  }

  private ResultActions refresh(JsonNode tokens) throws Exception {
    return send(
        "/api/v1/auth/refresh", "{\"refreshToken\":\"%s\"}".formatted(refreshToken(tokens)));
  }

  private ResultActions me(JsonNode tokens) throws Exception {
    return mvc.perform(
        get("/api/v1/users/me")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("accessToken").asString()));
  }

  private ResultActions send(String path, String content) throws Exception {
    return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(content));
  }

  private JsonNode body(ResultActions result) throws Exception {
    return json.readTree(result.andReturn().getResponse().getContentAsString());
  }

  private static String refreshToken(JsonNode tokens) {
    return tokens.get("refreshToken").asString();
  }
}
