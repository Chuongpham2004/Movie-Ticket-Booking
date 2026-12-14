package org.example.cinema.messaging;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Common wrapper of every message.
 *
 * @param messageId unique per event; consumers use it to drop duplicates
 * @param type event name, also the routing key, for example {@code payment.succeeded}
 * @param aggregateId the booking, showtime or other entity the event is about
 */
public record EventEnvelope(
    UUID messageId,
    String type,
    int version,
    Instant occurredAt,
    String correlationId,
    String aggregateId,
    JsonNode payload) {}
