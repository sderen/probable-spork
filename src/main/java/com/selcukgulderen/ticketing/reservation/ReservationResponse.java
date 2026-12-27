package com.selcukgulderen.ticketing.reservation;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/** {@code expiresAt} is only present while the reservation is PENDING. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReservationResponse(UUID id, UUID eventId, UUID userId, ReservationStatus status, int seats,
                                  Instant createdAt, Instant expiresAt) {

    static ReservationResponse from(Reservation r) {
        return new ReservationResponse(r.getId(), r.getEventId(), r.getUserId(), r.getStatus(), r.getSeats(),
                r.getCreatedAt(), r.getStatus() == ReservationStatus.PENDING ? r.getExpiresAt() : null);
    }
}
