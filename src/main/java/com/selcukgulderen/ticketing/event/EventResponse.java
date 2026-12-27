package com.selcukgulderen.ticketing.event;

import java.time.Instant;
import java.util.UUID;

public record EventResponse(UUID id, UUID ownerId, String title, String venue, Instant startsAt, Instant endsAt,
                            int capacity, int availableSeats, boolean published, long version) {

    static EventResponse from(Event event) {
        return new EventResponse(event.getId(), event.getOwnerId(), event.getTitle(), event.getVenue(),
                event.getStartsAt(), event.getEndsAt(), event.getCapacity(), event.availableSeats(),
                event.isPublished(), event.getVersion());
    }
}
