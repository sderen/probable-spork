package com.selcukgulderen.ticketing.event;

import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.web.PageQuery;
import com.selcukgulderen.ticketing.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
class EventController {

    private static final String CAN_MANAGE_EVENTS = "hasAnyRole('ORGANIZER', 'ADMIN')";

    private final EventService events;

    EventController(EventService events) {
        this.events = events;
    }

    record CreateEventRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 200) String venue,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            @NotNull @Positive Integer capacity) {

        EventDetails details() {
            return new EventDetails(title, venue, startsAt, endsAt, capacity);
        }
    }

    record UpdateEventRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 200) String venue,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            @NotNull @Positive Integer capacity,
            @NotNull Long version) {

        EventDetails details() {
            return new EventDetails(title, venue, startsAt, endsAt, capacity);
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CAN_MANAGE_EVENTS)
    EventResponse create(@Valid @RequestBody CreateEventRequest request, @AuthenticationPrincipal Jwt jwt) {
        return events.create(request.details(), CurrentUser.from(jwt));
    }

    @PutMapping("/{id}")
    @PreAuthorize(CAN_MANAGE_EVENTS)
    EventResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateEventRequest request,
                         @AuthenticationPrincipal Jwt jwt) {
        return events.update(id, request.details(), request.version(), CurrentUser.from(jwt));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize(CAN_MANAGE_EVENTS)
    EventResponse publish(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return events.publish(id, CurrentUser.from(jwt));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(CAN_MANAGE_EVENTS)
    void delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        events.delete(id, CurrentUser.from(jwt));
    }

    @GetMapping("/{id}")
    EventResponse get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return events.get(id, CurrentUser.from(jwt));
    }

    @GetMapping
    @PreAuthorize(CAN_MANAGE_EVENTS)
    PageResponse<EventResponse> list(@RequestParam(required = false) UUID ownerId,
                                     @Valid @ParameterObject @ModelAttribute PageQuery page,
                                     @AuthenticationPrincipal Jwt jwt) {
        return events.list(ownerId, page.sortedBy("startsAt"), CurrentUser.from(jwt));
    }

    @GetMapping("/public")
    @SecurityRequirements
        // no token needed
    PageResponse<EventResponse> searchPublished(@RequestParam(required = false) Instant from,
                                                @RequestParam(required = false) Instant to,
                                                @RequestParam(required = false) String q,
                                                @Valid @ParameterObject @ModelAttribute PageQuery page) {
        return events.searchPublished(from, to, q, page.sortedBy("startsAt"));
    }
}
