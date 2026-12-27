# 2. A lock on the event row prevents overselling

**Status:** accepted (chosen by Selçuk)

**Context.** Two requests can both read "1 seat left" and both take it.

**Decision.** `events.reserved_seats` counts the seats of PENDING and CONFIRMED reservations. Every change to a reservation (reserve, confirm, cancel, expire) first locks its event with `SELECT ... FOR UPDATE`. On PostgreSQL, Hibernate writes the slightly weaker `FOR NO KEY UPDATE`, which still excludes every other change. A database `CHECK (reserved_seats <= capacity)` also rejects wrong arithmetic.

**Why.** The seat rule stays in plain Java, where it is easy to read and test. One lock covers every race on an event, not only overselling. Each transaction takes one event lock, so these locks cannot deadlock.

**Alternatives.**

| Option | Good | Bad |
|---|---|---|
| Conditional `UPDATE ... WHERE reserved + n <= capacity` | Shortest lock time | The rule moves into SQL, and 0 rows does not say why |
| `@Version` with retries | No waiting when traffic is low | Many retries, and false failures, on popular events |
| `SUM(seats)` per request | No counter to maintain | Still needs a lock, and slows down as reservations grow |

**The CHECK does not replace the lock.** Without the lock, two requests both read 9 and both write 10. The counter looks valid while 11 seats are sold. We removed the lock to try it: 60 buyers got 60 reservations for 10 seats, and the CHECK never failed. `ConcurrencyTest` is what guards the lock, because it compares the counter with the actual reservations.

**Consequences.** Bookings for one event queue up; different events do not affect each other. Waiting requests hold a connection, so `lock_timeout=5s` turns a long wait into `503 BUSY`. PostgreSQL counts the 5 seconds separately for its place in the queue and for the lock itself, so a wait can last 10 seconds. If one event ever needs more throughput, the conditional update is the next step.

`version` still protects organizers from overwriting each other's edits. `reserved_seats` is excluded from it, so bookings do not make an edit look stale.
