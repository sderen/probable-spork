package com.selcukgulderen.ticketing.reservation;

import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Gives seats back when a customer never confirms. Each event gets its own short transaction.
 * Safe on several instances: the event lock makes a second one find nothing left to do.
 */
@Component
class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ReservationRepository repository;
    private final ReservationService service;
    private final Clock clock;

    ReservationExpiryJob(ReservationRepository repository, ReservationService service, Clock clock) {
        this.repository = repository;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.reservation.expiry-check-interval}")
    void run() {
        for (UUID eventId : repository.findEventIdsWithOverdue(clock.instant())) {
            try {
                int expired = service.expireOverdue(eventId);
                log.info("Expired {} reservations of event {}", expired, eventId);
            } catch (RuntimeException e) {
                log.error("Could not expire reservations of event {}", eventId, e);   // the next run retries
            }
        }
    }
}
