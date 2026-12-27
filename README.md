# Secure Ticketing & Reservation API

Organizers publish events, customers reserve seats. The service never sells a seat twice, and a retried request never books twice.

Java 21, Spring Boot 4, PostgreSQL 17, Flyway. Observability with OpenTelemetry, Prometheus, Loki, Tempo and Grafana.

## Run it

```bash
docker compose up --build
```

- API explorer: http://localhost:8080/swagger-ui.html
- Dashboards: http://localhost:3000 (no login)
- Alerts: http://localhost:9090/alerts
- The whole flow in one go: `python3 scripts/scenario.py demo`

The script runs on Windows, macOS and Linux. It needs Python 3.9 or newer and no extra packages. On Windows, type `py` instead of `python3`.

For the API and database only, run `docker compose up --build app`.

To run the application from your IDE or Maven, start only the database:

```bash
docker compose up -d db
```

Then set these environment variables, in IntelliJ under *Run configuration > Environment variables*, and start `TicketingApplication` or `mvn spring-boot:run`:

```
DB_URL=jdbc:postgresql://localhost:5432/ticketing?options=-c%20lock_timeout=5s;DB_USERNAME=ticketing;DB_PASSWORD=ticketing;JWT_SECRET=local-demo-key-do-not-use-in-production;SEED_ENABLED=true
```

The application contains no default address, password or key, and refuses to start without them. `docker-compose.yml` has demo values, which `DB_PASSWORD` and `JWT_SECRET` in your environment replace.

### Seed users

Created only when `SEED_ENABLED=true`, which docker-compose sets. The password of all three is `Password123!`.

| Email | Role |
|---|---|
| admin@ticketing.local | ADMIN |
| organizer@ticketing.local | ORGANIZER |
| customer@ticketing.local | CUSTOMER |

## Domain

```mermaid
stateDiagram-v2
    [*] --> PENDING: reserve (seats held)
    PENDING --> CONFIRMED: confirm
    PENDING --> CANCELLED: cancel, or 15 minutes pass
    CONFIRMED --> CANCELLED: cancel before the event starts
```

- **Event** owns the seat rule: reserved seats never exceed capacity. A draft is private to its owner until it is published.
- **Reservation** holds seats while PENDING or CONFIRMED. Cancelling or expiring gives them back.

Every change to a reservation locks its event first. This one rule prevents overselling and every other race on an event ([ADR 2](docs/adr/0002-event-row-lock-prevents-overselling.md)).

## Endpoints

| Method and path | Who |
|---|---|
| `POST /api/auth/register`, `/login`, `/refresh` | anyone |
| `GET /api/events/public?from&to&q` | anyone |
| `GET /api/events/{id}` | logged in; drafts only owner and admin |
| `GET /api/events?ownerId` | organizer (own events), admin |
| `POST /api/events`, `PUT` and `DELETE /api/events/{id}`, `POST /api/events/{id}/publish` | owner, admin |
| `POST /api/events/{id}/reservations` with `Idempotency-Key` | customer, admin |
| `POST /api/reservations/{id}/confirm`, `/cancel` | the customer who reserved, admin |
| `GET /api/reservations` | customer, admin (own reservations) |
| `PUT /api/admin/users/{id}/roles` | admin |

`GET /api/events/{id}`, `DELETE`, `GET /api/reservations` and the admin endpoint are additions to the brief. Full specification: [docs/openapi.json](docs/openapi.json), or `/v3/api-docs` while running.

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem responses with a stable `code`:

```json
{"title": "Conflict", "status": 409, "detail": "Only 2 seats are left.", "code": "NOT_ENOUGH_SEATS"}
```

Every endpoint lists its possible codes, with an example of each, in the OpenAPI spec. `INVALID_REQUEST` and `VALIDATION_FAILED` are 400, and the second one names the fields. Text inputs have a minimum and maximum length and a pattern, which the spec also shows. Patterns refuse what cannot be valid, such as control characters, and never "suspicious" characters: SQL uses parameters, and escaping HTML is the job of whoever displays the text.

## Authentication

1. `POST /api/auth/login` returns an access token (15 minutes) and a refresh token (7 days).
2. Send `Authorization: Bearer <access token>` with each request.
3. `POST /api/auth/refresh` swaps the refresh token for a new pair. Each refresh token works once. Using an old one ends the session.

A sample access token, signed with the demo key and long expired:

```
eyJhbGciOiJIUzI1NiJ9.eyJpc3MiOiJzZWN1cmUtdGlja2V0aW5nIiwic3ViIjoiZDViZGY4ZTgtZmVhYi00NjdjLWEyYzItYWMyOWQ5YWI2ZTAwIiwiZXhwIjoxNzk4MzU3NDU1LCJpYXQiOjE3OTgzNTY1NTUsInJvbGVzIjpbIkNVU1RPTUVSIl19.4dt0BxljXBkKjGe5VBCLxqQqHLBmRczN_TGbtJLmXG0
```

```json
{
  "iss": "secure-ticketing",
  "sub": "d5bdf8e8-feab-467c-a2c2-ac29d9ab6e00",
  "iat": 1798356555,
  "exp": 1798357455,
  "roles": ["CUSTOMER"]
}
```

Access is checked in three places: `SecurityConfig` (is a login needed), `@PreAuthorize` on controllers (is the role allowed), and services (does the caller own it).

## Observability

```mermaid
flowchart LR
    app[Ticketing API] -- "metrics, logs, traces" --> collector[OpenTelemetry Collector]
    collector --> Prometheus --> Grafana
    collector --> Loki --> Grafana
    collector --> Tempo --> Grafana
```

| Dashboard | Question it answers |
|---|---|
| [Business](http://localhost:3000/d/ticketing-business) | Are we selling, and what stops customers? |
| [Technical](http://localhost:3000/d/ticketing-technical) | Is the service healthy, and if not, where is the problem? |

<details>
<summary>Screenshots, taken during the sellout and hot-event scenarios</summary>

![Business dashboard](docs/images/dashboard-business.png)
![Technical dashboard](docs/images/dashboard-technical.png)
</details>

`scripts/scenario.py` creates traffic and real problems, waits until the alert fires, and repairs what it broke:

| Scenario | What happens | Alerts |
|---|---|---|
| `traffic` | Normal customers | none |
| `sellout` | 60 customers want 10 seats | `DemandExceedsSeats` |
| `login-attack` | Someone guesses passwords | `SuspiciousLogins` |
| `hot-event` | A transaction keeps one event locked | `SlowRequests`, `ConnectionPoolExhausted`, `HighErrorRate` |
| `stuck-expiry` | The expiry job cannot free an old hold | `HoldsNotExpiring` |
| `wrong-counter` | Someone edits the seat counter by hand | `SeatCounterMismatch` |
| `database-down` | The database stops | `HighErrorRate` |
| `service-down` | The service stops | `ServiceNotReporting` |

For example, `python3 scripts/scenario.py hot-event`. To find the cause, open the technical dashboard, pick a slow request and look at its trace: most of the time is in the query that ends with `for no key update`, which waits for the event lock.

Alert rules: [observability/prometheus/alerts.yml](observability/prometheus/alerts.yml).

## Tests

```bash
mvn test                       # H2, coverage report in target/site/jacoco/index.html
```

The same tests on PostgreSQL:

```bash
docker run -d --rm --name ticketing-test-db -p 5433:5432 \
  -e POSTGRES_USER=test -e POSTGRES_PASSWORD=test -e POSTGRES_DB=test postgres:17-alpine
TEST_DB_URL=jdbc:postgresql://localhost:5433/test TEST_DB_USERNAME=test TEST_DB_PASSWORD=test mvn test
```

| Kind | Where |
|---|---|
| Unit | `EventTest`, `ReservationTest` |
| Integration | `AuthApiTest`, `EventApiTest`, `ReservationApiTest`, `RateLimitTest`, `ReservationTelemetryTest` |
| Security | `AccessControlTest`, `AuthApiTest`, `InputValidationTest` |
| Documentation | `ApiDocumentationTest` fails when `docs/openapi.json` is out of date |
| Concurrency | `ConcurrencyTest` |

Compiler warnings fail the build.

## Decisions

1. [Packages follow the domain](docs/adr/0001-package-by-feature.md)
2. [A lock on the event row prevents overselling](docs/adr/0002-event-row-lock-prevents-overselling.md)
3. [The idempotency key commits with the reservation](docs/adr/0003-idempotency-key-in-the-same-transaction.md)
4. [PENDING holds seats for 15 minutes](docs/adr/0004-pending-holds-seats-and-expires.md)
5. [JWT access and single-use refresh tokens](docs/adr/0005-jwt-access-and-opaque-refresh-tokens.md)
6. [Rate limits in memory](docs/adr/0006-rate-limits-in-memory.md)
7. [Audit in the same transaction](docs/adr/0007-audit-in-the-same-transaction.md)
8. [H2 and PostgreSQL share migrations and tests](docs/adr/0008-same-migrations-on-h2-and-postgresql.md)
9. [Observability stack](docs/adr/0009-observability-stack.md)
10. [What we measure](docs/adr/0010-what-we-measure.md)

## Known limits

- Alerts are shown but not sent to anyone. Add an Alertmanager for that.
- Telemetry is not kept when the containers are removed.
- Rate limits count per instance (ADR 6). docker-compose raises the API limit to 1,200 per minute for the scenarios.
- A role change reaches a user with their next access token, within 15 minutes.
- There is no logout endpoint or payment step, as the brief has neither.
- Swagger UI is open to everyone. Turn it off in production with `SPRINGDOC_SWAGGER_UI_ENABLED=false` and `SPRINGDOC_API_DOCS_ENABLED=false`.
