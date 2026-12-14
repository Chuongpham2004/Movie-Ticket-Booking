package org.example.cinema.messaging;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/** Exchanges shared by all services, and the queue layout each consumer declares. */
public final class EventTopology {

  public static final String EVENTS_EXCHANGE = "cinema.events";
  public static final String DEAD_LETTER_EXCHANGE = "cinema.dead-letter";

  private EventTopology() {}

  /** A durable queue bound to the given event types, plus its {@code .dlq}. */
  public static Declarables queue(String name, String... eventTypes) {
    var events = new TopicExchange(EVENTS_EXCHANGE);
    var deadLetters = new DirectExchange(DEAD_LETTER_EXCHANGE);
    Queue queue =
        QueueBuilder.durable(name)
            .deadLetterExchange(DEAD_LETTER_EXCHANGE)
            .deadLetterRoutingKey(name)
            .build();
    Queue dlq = QueueBuilder.durable(name + ".dlq").build();
    Binding dlqBinding = BindingBuilder.bind(dlq).to(deadLetters).with(name);

    List<Declarable> all = new ArrayList<>(List.of(events, deadLetters, queue, dlq, dlqBinding));
    for (String type : eventTypes) {
      all.add(BindingBuilder.bind(queue).to(events).with(type));
    }
    return new Declarables(all);
  }
}
