package com.selcukgulderen.ticketing.shared.error;

import org.springframework.http.HttpStatus;

/** Every failure the API can report. Names and meanings are part of the API contract and appear in its OpenAPI spec. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields are not valid. The errors property names them."),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "The request cannot be read, or a required part is missing."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "A valid access token is required."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Your role does not allow this action."),

    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Email or password is wrong."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "The refresh token is unknown, expired or already used."),
    EMAIL_ALREADY_USED(HttpStatus.CONFLICT, "An account with this email already exists."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "There is no user with this id."),

    EVENT_NOT_FOUND(HttpStatus.NOT_FOUND, "There is no event with this id, or it is someone else's draft."),
    NOT_EVENT_OWNER(HttpStatus.FORBIDDEN, "The event belongs to another organizer."),
    INVALID_EVENT_PERIOD(HttpStatus.UNPROCESSABLE_CONTENT, "An event must start in the future and end after it starts."),
    EVENT_ALREADY_STARTED(HttpStatus.CONFLICT, "The event has already started."),
    EVENT_NOT_PUBLISHED(HttpStatus.CONFLICT, "The event is not open for reservations."),
    EVENT_HAS_RESERVATIONS(HttpStatus.CONFLICT, "An event that has had reservations cannot be deleted."),
    EVENT_CHANGED(HttpStatus.CONFLICT, "Someone changed the event after you loaded it."),
    CAPACITY_BELOW_RESERVED(HttpStatus.CONFLICT, "Capacity cannot go below the seats already reserved."),
    NOT_ENOUGH_SEATS(HttpStatus.CONFLICT, "Fewer seats are left than requested."),

    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "There is no reservation with this id, or it is someone else's."),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT, "The reservation was not confirmed in time."),
    RESERVATION_CANCELLED(HttpStatus.CONFLICT, "The reservation was cancelled or has expired."),

    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "The key was already used for a different request."),

    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Retry-After says how many seconds to wait."),
    BUSY(HttpStatus.SERVICE_UNAVAILABLE, "The service is very busy. Nothing was changed, so trying again is safe."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side.");

    private final HttpStatus status;
    private final String meaning;

    ErrorCode(HttpStatus status, String meaning) {
        this.status = status;
        this.meaning = meaning;
    }

    public HttpStatus status() {
        return status;
    }

    public String meaning() {
        return meaning;
    }
}
