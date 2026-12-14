package org.example.cinema.booking;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("booking")
record BookingProperties(Duration holdDuration, Duration expiryCheckInterval) {}
