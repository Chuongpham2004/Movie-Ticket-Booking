package org.example.cinema.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/** Puts the correlation ID on every log line and writes one line per finished request. */
class CorrelationIdFilter extends OncePerRequestFilter {

  private static final Logger log = LoggerFactory.getLogger(CorrelationIdFilter.class);

  /** Health checks and metric scrapes would drown the useful lines. */
  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return request.getRequestURI().startsWith("/actuator");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String id = CorrelationId.orNew(request.getHeader(CorrelationId.HEADER));
    response.setHeader(CorrelationId.HEADER, id);
    long started = System.nanoTime();
    try (var ignored = MDC.putCloseable(CorrelationId.MDC_KEY, id)) {
      chain.doFilter(request, response);
      // Without the query string, which may hold personal data.
      log.info(
          "{} {} {} in {} ms",
          request.getMethod(),
          request.getRequestURI(),
          response.getStatus(),
          TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }
  }
}
