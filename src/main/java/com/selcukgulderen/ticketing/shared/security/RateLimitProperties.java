package com.selcukgulderen.ticketing.shared.security;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(@Positive int authPerMinute, @Positive int apiPerMinute) {
}
