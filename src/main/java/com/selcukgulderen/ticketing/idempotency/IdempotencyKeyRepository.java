package com.selcukgulderen.ticketing.idempotency;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    Optional<IdempotencyKey> findByUserIdAndEndpointAndKey(UUID userId, String endpoint, String key);

    @Modifying
    @Query("delete from IdempotencyKey k where k.expiresAt <= :now")
    int deleteExpired(Instant now);
}
