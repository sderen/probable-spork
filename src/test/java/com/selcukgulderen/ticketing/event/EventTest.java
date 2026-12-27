package com.selcukgulderen.ticketing.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class EventTest {

    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final Instant START = NOW.plus(Duration.ofDays(10));

    @Test
    void lastSeatCanBeHeldButNotOneMore() {
        Event event = published(3);
        event.holdSeats(2, NOW);
        event.holdSeats(1, NOW);

        assertThat(event.availableSeats()).isZero();
        assertFails(ErrorCode.NOT_ENOUGH_SEATS, () -> event.holdSeats(1, NOW));
    }

    @Test
    void refusedHoldTakesNoSeats() {
        Event event = published(3);
        assertFails(ErrorCode.NOT_ENOUGH_SEATS, () -> event.holdSeats(4, NOW));
        assertThat(event.availableSeats()).isEqualTo(3);
    }

    @Test
    void hugeSeatCountDoesNotOverflow() {
        Event event = published(3);
        event.holdSeats(1, NOW);
        assertFails(ErrorCode.NOT_ENOUGH_SEATS, () -> event.holdSeats(Integer.MAX_VALUE, NOW));
    }

    @Test
    void releasedSeatsCanBeHeldAgain() {
        Event event = published(1);
        event.holdSeats(1, NOW);
        event.releaseSeats(1);
        event.holdSeats(1, NOW);
        assertThat(event.availableSeats()).isZero();
    }

    @Test
    void cannotReleaseMoreThanIsHeld() {
        Event event = published(5);
        event.holdSeats(1, NOW);
        assertThatIllegalArgumentException().isThrownBy(() -> event.releaseSeats(2));
    }

    @Test
    void draftTakesNoReservations() {
        assertFails(ErrorCode.EVENT_NOT_PUBLISHED, () -> draft(5).holdSeats(1, NOW));
    }

    @Test
    void reservationsCloseAtTheStart() {
        Event event = published(5);
        event.holdSeats(1, START.minusSeconds(1));
        assertFails(ErrorCode.EVENT_ALREADY_STARTED, () -> event.holdSeats(1, START));
    }

    @Test
    void capacityCanShrinkOnlyToWhatIsReserved() {
        Event event = published(10);
        event.holdSeats(4, NOW);

        assertFails(ErrorCode.CAPACITY_BELOW_RESERVED, () -> event.update(details(3), 0, NOW));
        event.update(details(4), 0, NOW);
        assertThat(event.availableSeats()).isZero();
    }

    @Test
    void staleEditIsRefused() {
        assertFails(ErrorCode.EVENT_CHANGED, () -> draft(5).update(details(6), 7, NOW));
    }

    @Test
    void startedEventCannotBeChangedOrPublished() {
        assertFails(ErrorCode.EVENT_ALREADY_STARTED, () -> published(5).update(details(6), 0, START));
        assertFails(ErrorCode.EVENT_ALREADY_STARTED, () -> draft(5).publish(START));
    }

    @Test
    void periodMustBeInTheFutureAndInOrder() {
        assertFails(ErrorCode.INVALID_EVENT_PERIOD, () -> event(NOW, START));
        assertFails(ErrorCode.INVALID_EVENT_PERIOD, () -> event(START, START));
    }

    private static Event published(int capacity) {
        Event event = draft(capacity);
        event.publish(NOW);
        return event;
    }

    private static Event draft(int capacity) {
        return new Event(UUID.randomUUID(), details(capacity), NOW);
    }

    private static Event event(Instant startsAt, Instant endsAt) {
        return new Event(UUID.randomUUID(), new EventDetails("Concert", "Hall", startsAt, endsAt, 1), NOW);
    }

    private static EventDetails details(int capacity) {
        return new EventDetails("Concert", "Hall", START, START.plus(Duration.ofHours(2)), capacity);
    }

    private static void assertFails(ErrorCode code, ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
