package org.example.cinema.identity;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuthController {

  private final AuthService auth;
  private final Captcha captcha;
  private final Map<String, Object> jwks;

  AuthController(AuthService auth, Captcha captcha, RSAKey signingKey) {
    this.auth = auth;
    this.captcha = captcha;
    this.jwks = new JWKSet(signingKey.toPublicJWK()).toJSONObject();
  }

  record RegisterRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Size(min = 8, max = 72) String password,
      @NotBlank @Size(max = 100) String fullName,
      @Size(max = 2048) String captchaToken) {}

  record LoginRequest(
      @NotBlank @Size(max = 254) String email,
      @NotBlank @Size(max = 72) String password,
      @Size(max = 2048) String captchaToken) {}

  record CaptchaSettings(String siteKey) {}

  record RefreshRequest(@NotBlank @Size(max = 100) String refreshToken) {}

  record Profile(UUID id, String email, String fullName, User.Role role) {
    static Profile of(User user) {
      return new Profile(user.id(), user.email(), user.fullName(), user.role());
    }
  }

  @PostMapping("/api/v1/auth/register")
  @ResponseStatus(HttpStatus.CREATED)
  Profile register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
    captcha.check(request.captchaToken(), "register", clientIp(http));
    return Profile.of(
        auth.register(request.email(), request.password(), request.fullName(), User.Role.USER));
  }

  @PostMapping("/api/v1/auth/login")
  AuthService.Tokens login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
    captcha.check(request.captchaToken(), "login", clientIp(http));
    return auth.login(request.email(), request.password());
  }

  /** Tells the web page whether to show the captcha, and with which public key. */
  @GetMapping("/api/v1/auth/captcha")
  CaptchaSettings captcha() {
    return new CaptchaSettings(captcha.siteKey());
  }

  // Nginx replaces X-Forwarded-For with the address it saw, so the header holds one address.
  private static String clientIp(HttpServletRequest http) {
    String forwarded = http.getHeader("X-Forwarded-For");
    return forwarded == null || forwarded.isBlank() ? http.getRemoteAddr() : forwarded.strip();
  }

  @PostMapping("/api/v1/auth/refresh")
  AuthService.Tokens refresh(@Valid @RequestBody RefreshRequest request) {
    return auth.refresh(request.refreshToken());
  }

  @PostMapping("/api/v1/auth/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void logout(@Valid @RequestBody RefreshRequest request) {
    auth.logout(request.refreshToken());
  }

  @GetMapping("/api/v1/users/me")
  Profile me(@AuthenticationPrincipal Jwt token) {
    return Profile.of(auth.get(UUID.fromString(token.getSubject())));
  }

  /** Public keys other services use to verify tokens. */
  @GetMapping("/internal/jwks")
  Map<String, Object> jwks() {
    return jwks;
  }
}
