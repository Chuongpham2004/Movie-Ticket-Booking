package org.example.cinema.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Sign-in and sign-up with the captcha on, against a stand-in for Cloudflare's check. */
@Tag("integration")
@SpringBootTest(
    properties = {"identity.captcha.site-key=site-key", "identity.captcha.secret=secret"})
@AutoConfigureMockMvc
class CaptchaIntegrationTests {

  @TestConfiguration
  static class Containers {
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17-alpine");
    }
  }

  /** What the stand-in received, one form body per check. */
  static final List<String> asked = new CopyOnWriteArrayList<>();

  static HttpServer cloudflare;

  // The token decides the answer: "ok-login", "ok-register", "refused", or "broken" for an error.
  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) throws Exception {
    cloudflare = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    cloudflare.createContext(
        "/siteverify",
        exchange -> {
          String form =
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          asked.add(URLDecoder.decode(form, StandardCharsets.UTF_8));
          String token = form.replaceAll(".*response=([^&]*).*", "$1");
          int status = token.equals("broken") ? 500 : 200;
          String body =
              switch (token) {
                case "ok-login" -> "{\"success\":true,\"action\":\"login\"}";
                case "ok-register" -> "{\"success\":true,\"action\":\"register\"}";
                default -> "{\"success\":false,\"error-codes\":[\"invalid-input-response\"]}";
              };
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          exchange.sendResponseHeaders(status, body.length());
          exchange.getResponseBody().write(body.getBytes(StandardCharsets.UTF_8));
          exchange.close();
        });
    cloudflare.start();
    registry.add(
        "identity.captcha.verify-url",
        () -> "http://127.0.0.1:" + cloudflare.getAddress().getPort() + "/siteverify");

    var generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    byte[] key = generator.generateKeyPair().getPrivate().getEncoded();
    registry.add("identity.private-key", () -> Base64.getEncoder().encodeToString(key));
  }

  @AfterAll
  static void stop() {
    cloudflare.stop(0);
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void clean() {
    jdbc.sql("DELETE FROM app_user WHERE role = 'USER'").update();
    asked.clear();
  }

  @Test
  void theWebPageLearnsThePublicKey() throws Exception {
    mvc.perform(get("/api/v1/auth/captcha"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.siteKey").value("site-key"));
  }

  @Test
  void signingUpAndInNeedsAnAcceptedToken() throws Exception {
    register(null)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));
    register("refused").andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));
    register("ok-register").andExpect(status().isCreated());

    login(null).andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));
    login("ok-login").andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").exists());

    // The secret, the token and the visitor's address go to Cloudflare.
    assertThat(asked)
        .last()
        .asString()
        .contains("secret=secret", "response=ok-login", "remoteip=198.51.100.7");
  }

  @Test
  void aTokenForAnotherFormIsRefused() throws Exception {
    register("ok-register").andExpect(status().isCreated());
    login("ok-register")
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.code").value("CAPTCHA_FAILED"));
  }

  @Test
  void whenCloudflareCannotAnswerNobodyGetsIn() throws Exception {
    register("ok-register").andExpect(status().isCreated());
    login("broken")
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("CAPTCHA_UNAVAILABLE"));
  }

  private ResultActions register(String token) throws Exception {
    return send(
        "/api/v1/auth/register",
        "{\"email\":\"an@example.com\",\"password\":\"secret-password\",\"fullName\":\"An\""
            + captcha(token));
  }

  private ResultActions login(String token) throws Exception {
    return send(
        "/api/v1/auth/login",
        "{\"email\":\"an@example.com\",\"password\":\"secret-password\"" + captcha(token));
  }

  private static String captcha(String token) {
    return token == null ? "}" : ",\"captchaToken\":\"" + token + "\"}";
  }

  private ResultActions send(String path, String body) throws Exception {
    return mvc.perform(
        post(path)
            .header("X-Forwarded-For", "198.51.100.7")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
