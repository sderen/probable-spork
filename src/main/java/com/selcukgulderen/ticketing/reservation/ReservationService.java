package com.selcukgulderen.ticketing.reservation;

import com.selcukgulderen.ticketing.audit.AuditService;
import com.selcukgulderen.ticketing.event.Event;
import com.selcukgulderen.ticketing.event.EventRepository;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.web.PageResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One rule keeps this class safe under load: <b>every change to a reservation first locks its event</b>.
 * So reserve, confirm, cancel and expire on one event run one after another, seat counts cannot drift,
 * and a deadlock is impossible because each transaction takes only one of these locks.
 */
@Service
public class ReservationService {

    private final ReservationRepository reservations;
    private final EventRepository events;
    private final ReservationProperties properties;
    private final AuditService audit;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    ReservationService(ReservationRepository reservations, EventRepository events, ReservationProperties properties,
                       AuditService audit, ApplicationEventPublisher publisher, Clock clock) {
        this.reservations = reservations;
        this.events = events;
        this.properties = properties;
        this.audit = audit;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Transactional
    public ReservationResponse reserve(UUID eventId, int seats, CurrentUser user) {
        Event event = events.findForUpdate(eventId).orElseThrow(() ->
                new BusinessException(ErrorCode.EVENT_NOT_FOUND, "There is no event with this id."));
        Instant now = clock.instant();
        event.holdSeats(seats, now);
        Reservation reservation = reservations.save(
                new Reservation(eventId, user.id(), seats, now, properties.holdDuration()));
        record(user.id(), ReservationChange.CREATED, reservation);
        return ReservationResponse.from(reservation);
    }

    @Transactional
    public ReservationResponse confirm(UUID id, CurrentUser user) {
        lockEventOf(id);
        Reservation reservation = findOwned(id, user);
        if (reservation.confirm(clock.instant())) {
            record(user.id(), ReservationChange.CONFIRMED, reservation);
        }
        return ReservationResponse.from(reservation);
    }

    @Transactional
    public ReservationResponse cancel(UUID id, CurrentUser user) {
        Event event = lockEventOf(id);
        Reservation reservation = findOwned(id, user);
        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            event.requireNotStarted(clock.instant());
        }
        if (reservation.cancel()) {
            event.releaseSeats(reservation.getSeats());
            record(user.id(), ReservationChange.CANCELLED, reservation);
        }
        return ReservationResponse.from(reservation);
    }

    @Transactional(readOnly = true)
    public PageResponse<ReservationResponse> listOwn(Pageable pageable, CurrentUser user) {
        return PageResponse.of(reservations.findByUserId(user.id(), pageable), ReservationResponse::from);
    }

    /** Frees the seats of one event's overdue holds, and returns how many holds that were. */
    @Transactional
    public int expireOverdue(UUID eventId) {
        Event event = events.findForUpdate(eventId).orElseThrow();
        List<Reservation> overdue = reservations.findOverdue(eventId, clock.instant());
        for (Reservation reservation : overdue) {
            reservation.cancel();
            event.releaseSeats(reservation.getSeats());
            record(null, ReservationChange.EXPIRED, reservation);
        }
        return overdue.size();
    }

    private Event lockEventOf(UUID reservationId) {
        return reservations.findEventId(reservationId)
                .flatMap(events::findForUpdate)
                .orElseThrow(ReservationService::notFound);
    }

    /** Someone else's reservation looks as if it does not exist. */
    private Reservation findOwned(UUID id, CurrentUser user) {
        return reservations.findById(id)
                .filter(reservation -> user.canActFor(reservation.getUserId()))
                .orElseThrow(ReservationService::notFound);
    }

    private void record(UUID actorId, ReservationChange change, Reservation reservation) {
        audit.record(actorId, change.auditAction(), "Reservation", reservation.getId());
        publisher.publishEvent(new ReservationChanged(
                change, reservation.getId(), reservation.getEventId(), reservation.getSeats()));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.RESERVATION_NOT_FOUND, "There is no reservation with this id.");
    }
}
