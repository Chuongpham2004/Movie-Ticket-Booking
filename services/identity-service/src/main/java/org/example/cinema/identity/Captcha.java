package org.example.cinema.identity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import org.example.cinema.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Cloudflare Turnstile on sign-in and sign-up. Without a secret it is off, which is how tests, CI
 * and a developer's machine run. When Cloudflare cannot be asked, the request is refused: an open
 * door is worse than a short wait.
 */
@Component
class Captcha {

  private static final Logger log = LoggerFactory.getLogger(Captcha.class);

  private final IdentityProperties.Captcha settings;
  private final RestClient http;

  Captcha(IdentityProperties properties) {
    this.settings = properties.captcha();
    var requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
    requests.setReadTimeout(Duration.ofSeconds(3));
    this.http = RestClient.builder().requestFactory(requests).build();
  }

  boolean enabled() {
    return settings.secret() != null && !settings.secret().isBlank();
  }

  /** The public key the web page needs to show the widget, or null when the check is off. */
  String siteKey() {
    return enabled() ? settings.siteKey() : null;
  }

  /** Throws unless Cloudflare confirms the token was made for this action. */
  void check(String token, String action, String clientIp) {
    if (!enabled()) {
      return;
    }
    if (token == null || token.isBlank()) {
      throw failed("Complete the captcha");
    }
    var form = new LinkedMultiValueMap<String, String>();
    form.add("secret", settings.secret());
    form.add("response", token);
    if (clientIp != null) {
      form.add("remoteip", clientIp);
    }
    Verdict verdict;
    try {
      verdict =
          http.post()
              .uri(settings.verifyUrl())
              .contentType(MediaType.APPLICATION_FORM_URLENCODED)
              .body(form)
              .retrieve()
              .body(Verdict.class);
    } catch (RestClientException e) {
      log.warn("Turnstile could not be asked: {}", e.getMessage());
      throw new ApiException(
          HttpStatus.SERVICE_UNAVAILABLE, "CAPTCHA_UNAVAILABLE", "The captcha cannot be checked");
    }
    if (verdict == null || !verdict.success()) {
      log.info("Turnstile refused a token: {}", verdict == null ? "no answer" : verdict.errors());
      throw failed("The captcha was not accepted");
    }
    // A token made for one form must not open another.
    if (verdict.action() != null
        && !verdict.action().isBlank()
        && !verdict.action().equals(action)) {
      throw failed("The captcha was made for another form");
    }
  }

  private static ApiException failed(String message) {
    return ApiException.unprocessable("CAPTCHA_FAILED", message);
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Verdict(
      boolean success, String action, @JsonProperty("error-codes") List<String> errors) {}
}
