package com.selcukgulderen.ticketing.reservation;

import com.selcukgulderen.ticketing.idempotency.IdempotencyService;
import com.selcukgulderen.ticketing.idempotency.IdempotencyService.Outcome;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.web.PageQuery;
import com.selcukgulderen.ticketing.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
class ReservationController {

    private static final String RESERVE = "POST /api/events/{id}/reservations";

    private final ReservationService reservations;
    private final IdempotencyService idempotency;

    ReservationController(ReservationService reservations, IdempotencyService idempotency) {
        this.reservations = reservations;
        this.idempotency = idempotency;
    }

    record ReserveRequest(@NotNull @Positive Integer seats) {
    }

    /** The only endpoint that needs a key: repeating it would take seats twice. */
    @PostMapping("/api/events/{eventId}/reservations")
    ResponseEntity<ReservationResponse> reserve(@PathVariable UUID eventId,
                                                @RequestHeader("Idempotency-Key") String key,
                                                @Valid @RequestBody ReserveRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        String fingerprint = "event=" + eventId + ";seats=" + request.seats();
        Outcome<ReservationResponse> outcome = idempotency.runOnce(
                user.id(), RESERVE, key, fingerprint, ReservationResponse.class,
                () -> reservations.reserve(eventId, request.seats(), user));
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Idempotency-Replayed", String.valueOf(outcome.replayed()))
                .body(outcome.response());
    }

    @PostMapping("/api/reservations/{id}/confirm")
    ReservationResponse confirm(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return reservations.confirm(id, CurrentUser.from(jwt));
    }

    @PostMapping("/api/reservations/{id}/cancel")
    ReservationResponse cancel(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return reservations.cancel(id, CurrentUser.from(jwt));
    }

    @GetMapping("/api/reservations")
    PageResponse<ReservationResponse> listOwn(@Valid @ParameterObject @ModelAttribute PageQuery page,
                                              @AuthenticationPrincipal Jwt jwt) {
        return reservations.listOwn(page.sortedBy("createdAt"), CurrentUser.from(jwt));
    }
}
