package com.selcukgulderen.ticketing;

import static org.assertj.core.api.Assertions.assertThat;

import com.selcukgulderen.ticketing.event.Event;
import com.selcukgulderen.ticketing.event.EventRepository;
import com.selcukgulderen.ticketing.idempotency.IdempotencyService;
import com.selcukgulderen.ticketing.reservation.Reservation;
import com.selcukgulderen.ticketing.reservation.ReservationRepository;
import com.selcukgulderen.ticketing.reservation.ReservationResponse;
import com.selcukgulderen.ticketing.reservation.ReservationService;
import com.selcukgulderen.ticketing.reservation.ReservationStatus;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.security.Role;
import com.selcukgulderen.ticketing.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Real threads and real transactions. All threads start at the same moment to collide as hard as possible. */
class ConcurrencyTest extends IntegrationTest {

    @Autowired
    private ReservationService service;
    @Autowired
    private IdempotencyService idempotency;
    @Autowired
    private ReservationRepository reservations;
    @Autowired
    private EventRepository events;

    @Test
    void sixtyBuyersForTenSeatsSellExactlyTen() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 10);
        CurrentUser customer = account(Role.CUSTOMER).asCurrentUser();

        Results<ReservationResponse> results = allAtOnce(60, i -> () -> service.reserve(event, 1, customer));

        assertThat(results.successes()).hasSize(10);
        assertThat(results.failures()).hasSize(50).containsOnly(ErrorCode.NOT_ENOUGH_SEATS);
        assertSeatsAddUp(event, 10);
    }

    @Test
    void sameKeyInParallelReservesOnce() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 10);
        CurrentUser customer = account(Role.CUSTOMER).asCurrentUser();

        Results<UUID> results = allAtOnce(10, i -> () -> idempotency.runOnce(
                customer.id(), "reserve", "same-key", "same-request", ReservationResponse.class,
                () -> service.reserve(event, 2, customer)).response().id());

        assertThat(results.failures()).isEmpty();
        assertThat(results.successes()).hasSize(10);
        assertThat(results.successes().stream().distinct()).hasSize(1);
        assertSeatsAddUp(event, 2);
    }

    @Test
    void parallelCancelsReleaseSeatsOnce() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 10);
        CurrentUser customer = account(Role.CUSTOMER).asCurrentUser();
        service.reserve(event, 5, customer);
        UUID cancelled = service.reserve(event, 3, customer).id();

        Results<ReservationResponse> results = allAtOnce(10, i -> () -> service.cancel(cancelled, customer));

        assertThat(results.failures()).isEmpty();
        assertSeatsAddUp(event, 5);
    }

    @Test
    void mixedTrafficKeepsSeatCountRight() throws Exception {
        UUID event = publishedEvent(account(Role.ORGANIZER), 20);
        CurrentUser customer = account(Role.CUSTOMER).asCurrentUser();

        Results<UUID> results = allAtOnce(40, i -> () -> {
            UUID id = service.reserve(event, 1 + i % 3, customer).id();
            if (i % 2 == 0) {
                service.confirm(id, customer);
            }
            if (i % 4 == 0) {
                service.cancel(id, customer);
            }
            return id;
        });

        assertThat(results.failures()).allMatch(code -> code == ErrorCode.NOT_ENOUGH_SEATS);
        Event after = events.findById(event).orElseThrow();
        assertSeatsAddUp(event, after.getCapacity() - after.availableSeats());
    }

    @Test
    void refreshTokenUsedInParallelWorksOnce() throws Exception {
        Account user = account(Role.CUSTOMER);
        Results<Integer> results = allAtOnce(6, i -> () ->
                refresh(user.refreshToken()).andReturn().getResponse().getStatus());
        assertThat(results.successes()).filteredOn(status -> status == 200).hasSize(1);
        assertThat(results.successes()).filteredOn(status -> status == 401).hasSize(5);
    }

    /** The counter on the event must equal the seats of its live reservations. */
    private void assertSeatsAddUp(UUID eventId, int expected) {
        Event event = events.findById(eventId).orElseThrow();
        int live = reservations.findAll().stream()
                .filter(r -> r.getEventId().equals(eventId) && r.getStatus() != ReservationStatus.CANCELLED)
                .mapToInt(Reservation::getSeats).sum();
        assertThat(live).isEqualTo(expected).isLessThanOrEqualTo(event.getCapacity());
        assertThat(event.getCapacity() - event.availableSeats()).isEqualTo(expected);
    }

    private record Results<T>(List<T> successes, List<ErrorCode> failures) {
    }

    /** Business failures are collected. Anything else fails the test. */
    private static <T> Results<T> allAtOnce(int threads, IntFunction<Callable<T>> task) throws Exception {
        Results<T> results = new Results<>(new ArrayList<>(), new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<T> work = task.apply(i);
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            for (Future<T> future : futures) {
                try {
                    results.successes().add(future.get());
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof BusinessException failure) {
                        results.failures().add(failure.code());
                    } else {
                        throw e;
                    }
                }
            }
        }
        return results;
    }
}
