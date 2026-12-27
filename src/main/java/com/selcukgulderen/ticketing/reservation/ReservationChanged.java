package com.selcukgulderen.ticketing.reservation;

import java.util.UUID;

/** Published inside the transaction. Listeners decide whether they need to wait for the commit. */
record ReservationChanged(ReservationChange change, UUID reservationId, UUID eventId, int seats) {
}
