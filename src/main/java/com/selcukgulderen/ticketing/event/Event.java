package com.selcukgulderen.ticketing.event;

import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.OptimisticLock;

/**
 * Owns the seat rule: {@code 0 <= reservedSeats <= capacity}, always.
 * Change it only after loading it with {@link EventRepository#findForUpdate}, which locks the row.
 */
@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID ownerId;
    private String title;
    private String venue;
    private Instant startsAt;
    private Instant endsAt;
    private int capacity;
    /** Seats held by PENDING and CONFIRMED reservations. Bookings must not make an organizer's edit look stale. */
    @OptimisticLock(excluded = true)
    private int reservedSeats;
    private boolean published;
    /** Changes when the event's details change. Clients send it back so nobody overwrites an edit unseen. */
    @Version
    private long version;

    protected Event() {
    }

    public Event(UUID ownerId, EventDetails details, Instant now) {
        this.ownerId = ownerId;
        apply(details, now);
    }

    public void update(EventDetails details, long expectedVersion, Instant now) {
        if (version != expectedVersion) {
            throw new BusinessException(ErrorCode.EVENT_CHANGED,
                    "Someone changed this event after you loaded it. Load it again and repeat your edit.");
        }
        if (published) {
            requireNotStarted(now);
        }
        if (details.capacity() < reservedSeats) {
            throw new BusinessException(ErrorCode.CAPACITY_BELOW_RESERVED,
                    "Capacity cannot go below the " + reservedSeats + " seats already reserved.");
        }
        apply(details, now);
    }

    /** Publishing twice is harmless, so a repeated request gets the same answer. */
    public void publish(Instant now) {
        if (!published) {
            requireNotStarted(now);
            published = true;
        }
    }

    public void holdSeats(int seats, Instant now) {
        if (seats <= 0) {
            throw new IllegalArgumentException("seats must be positive");
        }
        if (!published) {
            throw new BusinessException(ErrorCode.EVENT_NOT_PUBLISHED, "This event is not open for reservations.");
        }
        requireNotStarted(now);
        if (seats > availableSeats()) {
            throw new BusinessException(ErrorCode.NOT_ENOUGH_SEATS,
                    "Only " + availableSeats() + " seats are left.");
        }
        reservedSeats += seats;
    }

    public void releaseSeats(int seats) {
        if (seats <= 0 || seats > reservedSeats) {
            throw new IllegalArgumentException("cannot release " + seats + " of " + reservedSeats + " seats");
        }
        reservedSeats -= seats;
    }

    public void requireNotStarted(Instant now) {
        if (!now.isBefore(startsAt)) {
            throw new BusinessException(ErrorCode.EVENT_ALREADY_STARTED, "This event has already started.");
        }
    }

    public int availableSeats() {
        return capacity - reservedSeats;
    }

    private void apply(EventDetails details, Instant now) {
        if (!details.startsAt().isAfter(now) || !details.endsAt().isAfter(details.startsAt())) {
            throw new BusinessException(ErrorCode.INVALID_EVENT_PERIOD,
                    "An event must start in the future and end after it starts.");
        }
        title = details.title();
        venue = details.venue();
        startsAt = details.startsAt();
        endsAt = details.endsAt();
        capacity = details.capacity();
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public String getVenue() {
        return venue;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public int getCapacity() {
        return capacity;
    }

    public boolean isPublished() {
        return published;
    }

    public long getVersion() {
        return version;
    }
}
