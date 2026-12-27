package com.selcukgulderen.ticketing.shared.observability;

import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/** Metrics, traces and their export are configured in application.yml. This adds what Spring Boot leaves to us. */
@Configuration
class ObservabilityConfig {

    /** Logback starts before Spring, so its appender receives the OpenTelemetry instance afterwards. */
    @Bean
    InitializingBean connectLogsToOpenTelemetry(OpenTelemetry openTelemetry) {
        return () -> OpenTelemetryAppender.install(openTelemetry);
    }

    /** Health checks every few seconds would hide real requests in metrics and traces. */
    @Bean
    ObservationPredicate ignoreActuatorRequests() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier().getRequestURI().startsWith("/actuator"));
    }
}
