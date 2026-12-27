# 10. Business metrics are counted after commit, and the service checks itself

**Status:** accepted

**Decision.**
- `ReservationService` publishes a `ReservationChanged` event. `ReservationTelemetry` counts and logs it only after the transaction commits, so a rolled back reservation never reaches a dashboard.
- Every refusal is counted by its `ErrorCode` in the one place that handles errors.
- `InventoryMetrics` measures the database every 15 seconds. Two of its numbers check the service itself: holds that should have expired, and events whose seat counter differs from their reservations.
- Event and user ids are never metric tags, because each value would create a new time series. They are in the logs.

**Why the self-check.** A missing lock corrupts the seat counter without any error (ADR 2). Tests catch that before a release, this check catches it afterwards.

**Alternative.** Deriving metrics from `audit_logs` would save code, but would load the database with every dashboard refresh.

**Consequences.** The service does not know whether anyone listens to its events. If it stops between commit and counting, one count is lost. Money must be counted from the database, not from metrics. The self-check reads all reservations of upcoming events, so a large installation should run it less often.
