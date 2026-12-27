package com.selcukgulderen.ticketing.reservation;

import com.selcukgulderen.ticketing.audit.AuditAction;

/** What can happen to a reservation. EXPIRED and CANCELLED end in the same status but mean different things. */
enum ReservationChange {
    CREATED(AuditAction.RESERVATION_CREATED),
    CONFIRMED(AuditAction.RESERVATION_CONFIRMED),
    CANCELLED(AuditAction.RESERVATION_CANCELLED),
    EXPIRED(AuditAction.RESERVATION_EXPIRED);

    private final AuditAction auditAction;

    ReservationChange(AuditAction auditAction) {
        this.auditAction = auditAction;
    }

    AuditAction auditAction() {
        return auditAction;
    }
}
