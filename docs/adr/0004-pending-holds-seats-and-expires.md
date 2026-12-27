# 4. A PENDING reservation holds seats for 15 minutes

**Status:** accepted

**Context.** The brief does not say whether PENDING uses capacity. If it does not, confirming can fail for lack of seats. If it does and never ends, abandoned reservations block the event.

**Decision.** PENDING holds seats until `expires_at`, 15 minutes after creation (`app.reservation.hold-duration`). A job runs every 30 seconds, cancels overdue holds and gives their seats back.

- Confirming an overdue hold is refused, even if the job has not reached it yet.
- An expired reservation becomes CANCELLED, which keeps the brief's three states. The audit log says `RESERVATION_EXPIRED`.
- Confirmed reservations can be cancelled until the event starts.
- The customer who made the reservation confirms and cancels it, and so can an admin. The organizer cannot.

**Consequence.** Seats can come back up to 30 seconds late. The job is safe on several instances because it takes the event lock.
