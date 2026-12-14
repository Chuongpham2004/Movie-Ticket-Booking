package org.example.cinema.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Clock;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(
    afterName = {
      "org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration",
      "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration"
    })
@EnableScheduling
public class CinemaMessagingAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean
  Clock clock() {
    return Clock.systemUTC();
  }

  @Bean
  TopicExchange eventsExchange() {
    return new TopicExchange(EventTopology.EVENTS_EXCHANGE);
  }

  @Bean
  JacksonJsonMessageConverter eventMessageConverter(JsonMapper json) {
    return new JacksonJsonMessageConverter(json);
  }

  @Bean
  Outbox outbox(JdbcClient jdbc, JsonMapper json, Clock clock) {
    return new Outbox(jdbc, json, clock);
  }

  @Bean
  OutboxRelay outboxRelay(
      JdbcClient jdbc, RabbitTemplate rabbit, PlatformTransactionManager transactions) {
    return new OutboxRelay(jdbc, rabbit, new TransactionTemplate(transactions));
  }

  @Bean
  Inbox inbox(JdbcClient jdbc, PlatformTransactionManager transactions) {
    return new Inbox(jdbc, new TransactionTemplate(transactions));
  }

  @Bean
  MeterBinder outboxPendingMetric(JdbcClient jdbc) {
    return registry ->
        Gauge.builder("cinema.outbox.pending", jdbc, CinemaMessagingAutoConfiguration::countPending)
            .description("Events stored but not yet confirmed by the broker")
            .register(registry);
  }

  private static double countPending(JdbcClient jdbc) {
    return jdbc.sql("SELECT count(*) FROM outbox_event WHERE published_at IS NULL")
        .query(Long.class)
        .single();
  }
}
