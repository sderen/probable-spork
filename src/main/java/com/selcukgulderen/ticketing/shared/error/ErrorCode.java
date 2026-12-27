package com.selcukgulderen.ticketing.shared.error;

import org.springframework.http.HttpStatus;

/** Every business failure the API can report. The name is part of the API contract. */
public enum ErrorCode {
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED),
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND),

    EVENT_NOT_FOUND(HttpStatus.NOT_FOUND),
    NOT_EVENT_OWNER(HttpStatus.FORBIDDEN),
    INVALID_EVENT_PERIOD(HttpStatus.UNPROCESSABLE_CONTENT),
    EVENT_ALREADY_STARTED(HttpStatus.CONFLICT),
    EVENT_NOT_PUBLISHED(HttpStatus.CONFLICT),
    EVENT_HAS_RESERVATIONS(HttpStatus.CONFLICT),
    EVENT_CHANGED(HttpStatus.CONFLICT),
    CAPACITY_BELOW_RESERVED(HttpStatus.CONFLICT),
    NOT_ENOUGH_SEATS(HttpStatus.CONFLICT),

    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT),
    RESERVATION_CANCELLED(HttpStatus.CONFLICT),

    INVALID_IDEMPOTENCY_KEY(HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT),

    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
