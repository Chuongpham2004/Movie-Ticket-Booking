package org.example.cinema.schedule;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.example.cinema.web.ApiException;
import org.example.cinema.web.CorrelationIdInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Reads from another service. Each attempt is bounded in time, failures are tried three times, and
 * a service that keeps failing is left alone for ten seconds.
 */
class UpstreamClient {

  private static final Logger log = LoggerFactory.getLogger(UpstreamClient.class);

  private final String name;
  private final RestClient http;
  private final Retry retry;
  private final CircuitBreaker circuitBreaker;

  UpstreamClient(String name, URI baseUrl, RestClient.Builder builder) {
    this.name = name;
    var requests =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(1))
                .build());
    requests.setReadTimeout(Duration.ofSeconds(2));
    this.http =
        builder
            .clone()
            .baseUrl(baseUrl)
            .requestFactory(requests)
            .requestInterceptor(new CorrelationIdInterceptor())
            .build();
    this.retry =
        Retry.of(
            name,
            RetryConfig.custom()
                .maxAttempts(3)
                .intervalFunction(IntervalFunction.ofExponentialRandomBackoff(100, 2))
                .ignoreExceptions(CallNotPermittedException.class)
                .build());
    this.circuitBreaker =
        CircuitBreaker.of(
            name,
            CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .minimumNumberOfCalls(10)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
  }

  /** Empty when the resource does not exist. */
  <T> Optional<T> get(String path, UUID id, Class<T> type) {
    Supplier<Optional<T>> call =
        () -> {
          try {
            return Optional.ofNullable(http.get().uri(path, id).retrieve().body(type));
          } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
          }
        };
    try {
      return Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(circuitBreaker, call))
          .get();
    } catch (RestClientException | CallNotPermittedException ex) {
      log.warn("{} is unavailable: {}", name, ex.toString());
      throw new ApiException(
          HttpStatus.SERVICE_UNAVAILABLE, "UPSTREAM_UNAVAILABLE", name + " is unavailable");
    }
  }
}
