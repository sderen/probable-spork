package com.selcukgulderen.ticketing.event;

import java.time.Instant;

/** What an organizer can write. Everything else on an event is decided by the system. */
public record EventDetails(String title, String venue, Instant startsAt, Instant endsAt, int capacity) {
}
