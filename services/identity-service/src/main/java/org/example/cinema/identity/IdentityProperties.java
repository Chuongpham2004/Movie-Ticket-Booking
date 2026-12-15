package org.example.cinema.identity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("identity")
record IdentityProperties(
    @NotBlank String issuer,
    @NotBlank String privateKey,
    @NotNull Duration accessTokenTtl,
    @NotNull Duration refreshTokenTtl,
    String adminEmail,
    String adminPassword,
    @NotNull Captcha captcha) {

  /** Cloudflare Turnstile; off while the secret is empty. */
  record Captcha(String siteKey, String secret, @NotNull URI verifyUrl) {}
}
