package org.example.cinema.messaging;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stores events in the caller's transaction, so state and event are saved together or not at all.
 */
public class Outbox {

  private final JdbcClient jdbc;
  private final JsonMapper json;
  private final Clock clock;

  Outbox(JdbcClient jdbc, JsonMapper json, Clock clock) {
    this.jdbc = jdbc;
    this.json = json;
    this.clock = clock;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public UUID add(String type, Object aggregateId, Object payload) {
    var envelope =
        new EventEnvelope(
            UUID.randomUUID(),
            type,
            1,
            clock.instant(),
            MDC.get(Inbox.CORRELATION_MDC_KEY),
            aggregateId.toString(),
            json.valueToTree(payload));
    jdbc.sql(
            "INSERT INTO outbox_event (message_id, type, correlation_id, body) VALUES (?, ?, ?, ?)")
        .params(
            envelope.messageId(), type, envelope.correlationId(), json.writeValueAsString(envelope))
        .update();
    return envelope.messageId();
  }
}
