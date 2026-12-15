package org.example.cinema.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets administrators see Grafana inside the web app. A frame cannot send a bearer token, so the
 * app trades its token for a cookie that only goes to /grafana/, and Nginx asks this service about
 * that cookie before passing each request on to Grafana.
 */
@RestController
class MonitoringAccess {

  static final String COOKIE = "cinema_monitoring";
  private static final String PATH = "/grafana/";

  private final JwtDecoder tokens;

  MonitoringAccess(JwtDecoder tokens) {
    this.tokens = tokens;
  }

  /** The cookie expires with the token; the app asks again after each token refresh. */
  @PostMapping("/api/v1/users/me/monitoring-session")
  @PreAuthorize("hasRole('ADMIN')")
  ResponseEntity<Void> open(
      @AuthenticationPrincipal Jwt token,
      @RequestHeader(name = "X-Forwarded-Proto", required = false) String scheme) {
    Duration left = Duration.between(Instant.now(), token.getExpiresAt());
    return withCookie(token.getTokenValue(), left, scheme);
  }

  @DeleteMapping("/api/v1/users/me/monitoring-session")
  ResponseEntity<Void> close(
      @RequestHeader(name = "X-Forwarded-Proto", required = false) String scheme) {
    return withCookie("", Duration.ZERO, scheme);
  }

  /** Nginx's auth_request: 204 lets the request through, 401 stops it. */
  @GetMapping("/internal/monitoring-access")
  ResponseEntity<Void> check(@CookieValue(name = COOKIE, required = false) String token) {
    if (token == null || token.isBlank()) {
      return ResponseEntity.status(401).build();
    }
    try {
      List<String> roles = tokens.decode(token).getClaimAsStringList("roles");
      if (roles != null && roles.contains(User.Role.ADMIN.name())) {
        return ResponseEntity.noContent().build();
      }
    } catch (JwtException ex) {
      // Expired or forged: same answer as no cookie.
    }
    return ResponseEntity.status(401).build();
  }

  private static ResponseEntity<Void> withCookie(String value, Duration maxAge, String scheme) {
    ResponseCookie cookie =
        ResponseCookie.from(COOKIE, value)
            .httpOnly(true)
            .secure("https".equalsIgnoreCase(scheme))
            .sameSite("Strict")
            .path(PATH)
            .maxAge(maxAge.isNegative() ? Duration.ZERO : maxAge)
            .build();
    return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
  }
}
