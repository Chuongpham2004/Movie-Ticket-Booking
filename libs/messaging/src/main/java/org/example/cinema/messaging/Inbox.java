package org.example.cinema.messaging;

import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs an event handler at most once per message, in one transaction with the handler's changes.
 */
public class Inbox {

  static final String CORRELATION_MDC_KEY = "correlationId";

  private static final Logger log = LoggerFactory.getLogger(Inbox.class);

  private final JdbcClient jdbc;
  private final TransactionTemplate transaction;

  Inbox(JdbcClient jdbc, TransactionTemplate transaction) {
    this.jdbc = jdbc;
    this.transaction = transaction;
  }

  public void process(EventEnvelope event, Consumer<EventEnvelope> handler) {
    try (var ignored = MDC.putCloseable(CORRELATION_MDC_KEY, event.correlationId())) {
      transaction.executeWithoutResult(status -> {
        int inserted =
            jdbc.sql("INSERT INTO processed_message (message_id) VALUES (?) ON CONFLICT DO NOTHING")
                .param(event.messageId())
                .update();
        if (inserted == 0) {
          log.info("Skipped duplicate event {} ({})", event.messageId(), event.type());
          return;
        }
        handler.accept(event);
      });
    }
  }
}
