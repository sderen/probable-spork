package com.selcukgulderen.ticketing.reservation;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.reservation")
public record ReservationProperties(@NotNull Duration holdDuration, @NotNull Duration expiryCheckInterval,
                                    @NotNull Duration inventoryMetricsInterval) {
}
