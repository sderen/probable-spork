# 9. OpenTelemetry Collector with Prometheus, Loki, Tempo and Grafana

**Status:** accepted (Loki chosen by Selçuk)

**Decision.** The service pushes metrics, logs and traces over one protocol (OTLP) to one address, the OpenTelemetry Collector. The collector passes metrics to Prometheus, logs to Loki and traces to Tempo. Grafana shows all three.

**Why.** Replacing a backend changes the collector's configuration, not the service. Every log line carries its trace id, so one click leads from an error to the request and its SQL queries.

**Alternatives.**
- Elasticsearch searches free text better, but needs much more memory. We search by event, reservation and trace.
- Prometheus could scrape the service directly. That is simpler for metrics alone, but gives the service two ways out.
- The OpenTelemetry Java agent needs no code, but adds a second set of names and settings next to Spring's own.

**Alert rules** are Prometheus rules in one short file, reviewed like code. Grafana shows them too. No Alertmanager is included, so alerts are visible but nobody is paged.

**Consequences.** Metrics are pushed, so Prometheus cannot see that the service is gone. The alert `ServiceNotReporting` looks for missing data instead. When a pushed series ends, Prometheus still returns its last value for 5 minutes, so queries on current values use `last_over_time(...[1m])`.
