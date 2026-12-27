package com.selcukgulderen.ticketing.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2027-01-01T12:00:00Z");
    private static final Duration HOLD = Duration.ofMinutes(15);

    private final Reservation reservation =
            new Reservation(UUID.randomUUID(), UUID.randomUUID(), 2, NOW, HOLD);

    @Test
    void confirmingTwiceChangesNothingTheSecondTime() {
        assertThat(reservation.confirm(NOW)).isTrue();
        assertThat(reservation.confirm(NOW.plus(Duration.ofDays(1)))).isFalse();
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void cancellingTwiceChangesNothingTheSecondTime() {
        assertThat(reservation.cancel()).isTrue();
        assertThat(reservation.cancel()).isFalse();
    }

    @Test
    void confirmedCanStillBeCancelled() {
        reservation.confirm(NOW);
        assertThat(reservation.cancel()).isTrue();
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
    }

    @Test
    void cancelledCannotBeConfirmed() {
        reservation.cancel();
        assertFails(ErrorCode.RESERVATION_CANCELLED, NOW);
    }

    @Test
    void holdEndsExactlyAtItsDeadline() {
        assertThat(reservation.isOverdue(NOW.plus(HOLD).minusMillis(1))).isFalse();
        assertThat(reservation.isOverdue(NOW.plus(HOLD))).isTrue();
        assertFails(ErrorCode.RESERVATION_EXPIRED, NOW.plus(HOLD));
    }

    @Test
    void confirmedIsNeverOverdue() {
        reservation.confirm(NOW);
        assertThat(reservation.isOverdue(NOW.plus(Duration.ofDays(1)))).isFalse();
    }

    private void assertFails(ErrorCode code, Instant at) {
        assertThatThrownBy(() -> reservation.confirm(at)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
}
