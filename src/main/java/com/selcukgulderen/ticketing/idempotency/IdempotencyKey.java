package com.selcukgulderen.ticketing.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Remembers the answer to a request that must not run twice. */
@Entity
@Table(name = "idempotency_keys")
class IdempotencyKey {

    @Id
    @GeneratedValue
    private UUID id;
    private UUID userId;
    @Column(name = "idempotency_key")
    private String key;
    private String endpoint;
    private String requestHash;
    private String responseBody;
    private Instant createdAt;
    private Instant expiresAt;

    protected IdempotencyKey() {
    }

    IdempotencyKey(UUID userId, String endpoint, String key, String requestHash, Instant createdAt,
                   Instant expiresAt) {
        this.userId = userId;
        this.endpoint = endpoint;
        this.key = key;
        this.requestHash = requestHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    void complete(String response) {
        responseBody = response;
    }

    boolean isFor(String otherRequestHash) {
        return requestHash.equals(otherRequestHash);
    }

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    String getResponseBody() {
        return responseBody;
    }
}
