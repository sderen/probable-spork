package com.selcukgulderen.ticketing.reservation;

public enum ReservationStatus {
    /** Seats are held until the reservation expires. */
    PENDING,
    /** Seats are taken. */
    CONFIRMED,
    /** Seats are free again, because the customer cancelled or the hold expired. Final. */
    CANCELLED
}
