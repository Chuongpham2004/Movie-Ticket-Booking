package org.example.cinema.schedule;

import java.net.URI;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("schedule")
record ScheduleProperties(
    URI movieServiceUrl, URI cinemaServiceUrl, Duration cleaningTime, ZoneId timeZone) {}
