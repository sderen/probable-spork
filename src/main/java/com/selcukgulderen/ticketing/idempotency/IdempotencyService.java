package com.selcukgulderen.ticketing.idempotency;

import com.selcukgulderen.ticketing.shared.Hashing;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs an action at most once per key. The key and the action's own changes commit in one transaction,
 * so there is never a key without its result, or a result without its key.
 * If the action fails, the key is rolled back too, and the client may try again with it.
 */
@Service
public class IdempotencyService {

    private static final int MAX_KEY_LENGTH = 100;

    private final IdempotencyKeyRepository keys;
    private final IdempotencyProperties properties;
    private final TransactionTemplate transaction;
    private final Counter replays;
    private final JsonMapper json;
    private final Clock clock;

    IdempotencyService(IdempotencyKeyRepository keys, IdempotencyProperties properties,
                       TransactionTemplate transaction, JsonMapper json, MeterRegistry metrics,
                       Clock clock) {
        this.keys = keys;
        this.properties = properties;
        this.transaction = transaction;
        this.json = json;
        this.clock = clock;
        this.replays = Counter.builder("ticketing.idempotency.replays")
                .description("Repeated requests that were answered from the stored response")
                .register(metrics);
    }

    public record Outcome<T>(T response, boolean replayed) {
    }

    /** @param fingerprint everything that makes two requests the same request */
    public <T> Outcome<T> runOnce(UUID userId, String endpoint, String key, String fingerprint,
                                  Class<T> responseType, Supplier<T> action) {
        if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_IDEMPOTENCY_KEY,
                    "Idempotency-Key must have 1 to " + MAX_KEY_LENGTH + " characters.");
        }
        Attempt<T> attempt = new Attempt<>(userId, endpoint, key, Hashing.sha256(fingerprint), responseType, action);
        try {
            return transaction.execute(status -> replayOrRun(attempt));
        } catch (KeyTakenException e) {
            // An identical request was running at the same time and has just committed, so now we can replay it.
            return transaction.execute(status -> replayOrRun(attempt));
        }
    }

    @Scheduled(fixedDelayString = "${app.cleanup-interval}")
    @Transactional
    void deleteExpiredKeys() {
        keys.deleteExpired(clock.instant());
    }

    private <T> Outcome<T> replayOrRun(Attempt<T> attempt) {
        Instant now = clock.instant();
        Optional<IdempotencyKey> earlier =
                keys.findByUserIdAndEndpointAndKey(attempt.userId(), attempt.endpoint(), attempt.key());
        if (earlier.isPresent() && !earlier.get().isExpired(now)) {
            return replay(earlier.get(), attempt);
        }
        earlier.ifPresent(expired -> {
            keys.delete(expired);
            keys.flush();
        });
        IdempotencyKey claimed = claim(attempt, now);
        T response = attempt.action().get();
        claimed.complete(json.writeValueAsString(response));
        return new Outcome<>(response, false);
    }

    private <T> Outcome<T> replay(IdempotencyKey earlier, Attempt<T> attempt) {
        if (!earlier.isFor(attempt.requestHash())) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "This Idempotency-Key was already used for a different request.");
        }
        replays.increment();
        return new Outcome<>(json.readValue(earlier.getResponseBody(), attempt.responseType()), true);
    }

    /** The unique constraint decides who wins. A parallel duplicate waits here until the winner commits. */
    private IdempotencyKey claim(Attempt<?> attempt, Instant now) {
        try {
            return keys.saveAndFlush(new IdempotencyKey(attempt.userId(), attempt.endpoint(), attempt.key(),
                    attempt.requestHash(), now, now.plus(properties.ttl())));
        } catch (DataIntegrityViolationException e) {
            throw new KeyTakenException(e);
        }
    }

    private record Attempt<T>(UUID userId, String endpoint, String key, String requestHash,
                              Class<T> responseType, Supplier<T> action) {
    }

    private static final class KeyTakenException extends RuntimeException {
        KeyTakenException(Throwable cause) {
            super(cause);
        }
    }
}
