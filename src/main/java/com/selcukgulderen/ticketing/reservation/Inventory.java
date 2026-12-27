package com.selcukgulderen.ticketing.reservation;

/**
 * The state of all upcoming published events at one moment.
 *
 * @param overdueHolds    holds that the expiry job should have ended by now
 * @param mismatchedEvents events whose seat counter differs from their reservations. Must always be 0.
 */
public record Inventory(long upcomingEvents, long capacity, long reservedSeats, long pendingSeats,
                 long overdueHolds, long mismatchedEvents) {
}
