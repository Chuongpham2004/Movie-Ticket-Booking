package org.example.cinema.messaging;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** Real PostgreSQL and RabbitMQ for integration tests; import it into the test class. */
@TestConfiguration(proxyBeanMethods = false)
public class MessagingContainers {

  @Bean
  @ServiceConnection
  static PostgreSQLContainer postgres() {
    return new PostgreSQLContainer("postgres:17-alpine");
  }

  @Bean
  @ServiceConnection
  static RabbitMQContainer rabbitmq() {
    return new RabbitMQContainer("rabbitmq:4-management-alpine");
  }
}
