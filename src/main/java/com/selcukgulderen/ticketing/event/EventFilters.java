package com.selcukgulderen.ticketing.event;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Optional search conditions. A missing value means "do not filter". */
final class EventFilters {

    private static final char ESCAPE = '\\';

    private EventFilters() {
    }

    static Specification<Event> published() {
        return (event, query, cb) -> cb.isTrue(event.get("published"));
    }

    static Specification<Event> ownedBy(UUID ownerId) {
        return ownerId == null ? Specification.unrestricted()
                : (event, query, cb) -> cb.equal(event.get("ownerId"), ownerId);
    }

    static Specification<Event> startsFrom(Instant from) {
        return from == null ? Specification.unrestricted()
                : (event, query, cb) -> cb.greaterThanOrEqualTo(event.get("startsAt"), from);
    }

    static Specification<Event> startsUntil(Instant to) {
        return to == null ? Specification.unrestricted()
                : (event, query, cb) -> cb.lessThanOrEqualTo(event.get("startsAt"), to);
    }

    /** Title or venue contains the text. % and _ are treated as ordinary characters. */
    static Specification<Event> mentions(String text) {
        if (text == null || text.isBlank()) {
            return Specification.unrestricted();
        }
        String escaped = text.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        String pattern = "%" + escaped + "%";
        return (event, query, cb) -> cb.or(
                cb.like(cb.lower(event.get("title")), pattern, ESCAPE),
                cb.like(cb.lower(event.get("venue")), pattern, ESCAPE));
    }
}
