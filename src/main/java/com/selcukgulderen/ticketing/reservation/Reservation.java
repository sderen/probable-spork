package com.selcukgulderen.ticketing.reservation;

import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * PENDING becomes CONFIRMED or CANCELLED, and CONFIRMED can become CANCELLED.
 * Status changes return whether anything changed, so repeating a request is safe.
 */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID eventId;
    private UUID userId;
    @Enumerated(EnumType.STRING)
    private ReservationStatus status;
    private int seats;
    private Instant createdAt;
    private Instant expiresAt;

    protected Reservation() {
    }

    public Reservation(UUID eventId, UUID userId, int seats, Instant now, Duration holdDuration) {
        this.eventId = eventId;
        this.userId = userId;
        this.seats = seats;
        this.status = ReservationStatus.PENDING;
        this.createdAt = now;
        this.expiresAt = now.plus(holdDuration);
    }

    public boolean confirm(Instant now) {
        return switch (status) {
            case CONFIRMED -> false;
            case CANCELLED -> throw new BusinessException(ErrorCode.RESERVATION_CANCELLED,
                    "This reservation was cancelled or has expired.");
            case PENDING -> {
                if (isOverdue(now)) {
                    throw new BusinessException(ErrorCode.RESERVATION_EXPIRED,
                            "This reservation was not confirmed in time.");
                }
                status = ReservationStatus.CONFIRMED;
                yield true;
            }
        };
    }

    public boolean cancel() {
        if (status == ReservationStatus.CANCELLED) {
            return false;
        }
        status = ReservationStatus.CANCELLED;
        return true;
    }

    public boolean isOverdue(Instant now) {
        return status == ReservationStatus.PENDING && !now.isBefore(expiresAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getUserId() {
        return userId;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public int getSeats() {
        return seats;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
