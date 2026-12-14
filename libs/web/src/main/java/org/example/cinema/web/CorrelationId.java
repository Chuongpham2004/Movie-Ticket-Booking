package org.example.cinema.web;

import java.util.UUID;
import java.util.regex.Pattern;

/** Identifier that links every log line and message belonging to one client request. */
public final class CorrelationId {

  public static final String HEADER = "X-Correlation-ID";
  public static final String MDC_KEY = "correlationId";

  private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{8,64}");

  private CorrelationId() {}

  /** Returns the candidate when it is safe to log, otherwise a new identifier. */
  public static String orNew(String candidate) {
    return candidate != null && VALID.matcher(candidate).matches()
        ? candidate
        : UUID.randomUUID().toString();
  }
}
