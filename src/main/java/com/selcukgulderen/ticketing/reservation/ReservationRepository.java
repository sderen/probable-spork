package com.selcukgulderen.ticketing.reservation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReservationRepository extends JpaRepository<Reservation, UUID> {

    Page<Reservation> findByUserId(UUID userId, Pageable pageable);

    /** Returns only the id, so the reservation itself is first read after its event is locked. */
    @Query("select r.eventId from Reservation r where r.id = :id")
    Optional<UUID> findEventId(UUID id);

    @Query("""
            select distinct r.eventId from Reservation r
            where r.status = com.selcukgulderen.ticketing.reservation.ReservationStatus.PENDING and r.expiresAt <= :now
            """)
    List<UUID> findEventIdsWithOverdue(Instant now);

    @Query("""
            select r from Reservation r
            where r.eventId = :eventId
              and r.status = com.selcukgulderen.ticketing.reservation.ReservationStatus.PENDING and r.expiresAt <= :now
            """)
    List<Reservation> findOverdue(UUID eventId, Instant now);

    /** One statement, so all numbers come from the same moment. */
    @Query("""
            select new com.selcukgulderen.ticketing.reservation.Inventory(
                count(e),
                coalesce(sum(e.capacity), 0),
                coalesce(sum(e.reservedSeats), 0),
                (select coalesce(sum(p.seats), 0) from Reservation p
                 where p.status = com.selcukgulderen.ticketing.reservation.ReservationStatus.PENDING),
                (select count(o) from Reservation o
                 where o.status = com.selcukgulderen.ticketing.reservation.ReservationStatus.PENDING
                   and o.expiresAt <= :overdueSince),
                (select count(d) from Event d where d.startsAt > :now and d.reservedSeats <>
                    (select coalesce(sum(r.seats), 0) from Reservation r where r.eventId = d.id
                     and r.status <> com.selcukgulderen.ticketing.reservation.ReservationStatus.CANCELLED)))
            from Event e where e.published = true and e.startsAt > :now
            """)
    Inventory measureInventory(Instant now, Instant overdueSince);
}
