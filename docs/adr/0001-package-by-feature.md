# 1. Packages follow the domain, layers live inside them

**Status:** accepted

**Context.** The domain is small: users, events, reservations. A reader should find it in the folder names.

**Decision.** One package per feature (`auth`, `user`, `event`, `reservation`, `idempotency`, `audit`), plus `shared` for errors, security and web helpers. Inside a feature the layers are controller → service → entity and repository.

- Rules about one object live in that entity (`Event.holdSeats`, `Reservation.confirm`) and are tested without Spring.
- Services own transactions, locks, ownership checks and audit.
- Controllers translate HTTP and nothing else.
- Dependencies go one way: `reservation → event → shared`. `shared` knows no feature.

**Alternatives.** Hexagonal architecture with ports and separate persistence models would double the number of classes here, for a database we do not plan to swap. Top-level `controller/service/repository` packages scatter each feature over the project.

**Consequence.** Entities carry JPA annotations, so the domain is not framework free. We accept that.
