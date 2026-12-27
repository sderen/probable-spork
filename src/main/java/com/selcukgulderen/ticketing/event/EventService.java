package com.selcukgulderen.ticketing.event;

import static com.selcukgulderen.ticketing.event.EventFilters.mentions;
import static com.selcukgulderen.ticketing.event.EventFilters.ownedBy;
import static com.selcukgulderen.ticketing.event.EventFilters.published;
import static com.selcukgulderen.ticketing.event.EventFilters.startsFrom;
import static com.selcukgulderen.ticketing.event.EventFilters.startsUntil;

import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditService;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class EventService {

    private final EventRepository events;
    private final AuditService audit;
    private final Clock clock;

    EventService(EventRepository events, AuditService audit, Clock clock) {
        this.events = events;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    EventResponse create(EventDetails details, CurrentUser user) {
        Event event = events.saveAndFlush(new Event(user.id(), details, clock.instant()));
        audit(AuditAction.EVENT_CREATED, event, user);
        return EventResponse.from(event);
    }

    @Transactional
    EventResponse update(UUID id, EventDetails details, long expectedVersion, CurrentUser user) {
        Event event = lockOwned(id, user);
        event.update(details, expectedVersion, clock.instant());
        audit(AuditAction.EVENT_UPDATED, event, user);
        events.flush();   // so the response carries the new version
        return EventResponse.from(event);
    }

    @Transactional
    EventResponse publish(UUID id, CurrentUser user) {
        Event event = lockOwned(id, user);
        if (!event.isPublished()) {
            event.publish(clock.instant());
            audit(AuditAction.EVENT_PUBLISHED, event, user);
            events.flush();
        }
        return EventResponse.from(event);
    }

    /** Only while nobody has ever reserved, because reservations are history we keep. */
    @Transactional
    void delete(UUID id, CurrentUser user) {
        Event event = lockOwned(id, user);
        if (events.hasReservations(id)) {
            throw new BusinessException(ErrorCode.EVENT_HAS_RESERVATIONS,
                    "An event that has had reservations cannot be deleted.");
        }
        events.delete(event);
        audit(AuditAction.EVENT_DELETED, event, user);
    }

    /** Drafts are private: to anyone else they look as if they do not exist. */
    @Transactional(readOnly = true)
    EventResponse get(UUID id, CurrentUser user) {
        return events.findById(id)
                .filter(event -> event.isPublished() || user.canActFor(event.getOwnerId()))
                .map(EventResponse::from)
                .orElseThrow(EventService::notFound);
    }

    /** Organizers see their own events. Admins see everyone's, or one owner's. */
    @Transactional(readOnly = true)
    PageResponse<EventResponse> list(UUID ownerId, Pageable pageable, CurrentUser user) {
        UUID owner = ownerId == null && !user.isAdmin() ? user.id() : ownerId;
        if (owner != null && !user.canActFor(owner)) {
            throw new BusinessException(ErrorCode.NOT_EVENT_OWNER, "You can only list your own events.");
        }
        return PageResponse.of(events.findAll(ownedBy(owner), pageable), EventResponse::from);
    }

    /** Without a start date, only events that are still ahead. */
    @Transactional(readOnly = true)
    PageResponse<EventResponse> searchPublished(Instant from, Instant to, String text, Pageable pageable) {
        Instant start = from == null ? clock.instant() : from;
        return PageResponse.of(events.findAll(
                published().and(startsFrom(start)).and(startsUntil(to)).and(mentions(text)), pageable),
                EventResponse::from);
    }

    private Event lockOwned(UUID id, CurrentUser user) {
        Event event = events.findForUpdate(id).orElseThrow(EventService::notFound);
        if (user.canActFor(event.getOwnerId())) {
            return event;
        }
        // A stranger may know that a published event exists, but not that a draft does.
        throw event.isPublished()
                ? new BusinessException(ErrorCode.NOT_EVENT_OWNER, "Only the owner can change this event.")
                : notFound();
    }

    private void audit(AuditAction action, Event event, CurrentUser user) {
        audit.record(user.id(), action, "Event", event.getId());
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.EVENT_NOT_FOUND, "There is no event with this id.");
    }
}
