package org.example.cinema.web;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param publicGet path patterns readable without a token
 * @param publicPost path patterns that accept POST without a token
 */
@ConfigurationProperties("cinema.security")
record SecurityProperties(
    @DefaultValue List<String> publicGet, @DefaultValue List<String> publicPost) {}
