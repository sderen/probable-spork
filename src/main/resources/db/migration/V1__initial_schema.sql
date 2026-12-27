-- Plain SQL that both PostgreSQL and H2 (PostgreSQL mode) accept, so tests run the real migrations.

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_login_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE user_roles (
    user_id UUID        NOT NULL,
    role    VARCHAR(20) NOT NULL,
    CONSTRAINT pk_user_roles PRIMARY KEY (user_id, role),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_user_roles_role CHECK (role IN ('ADMIN', 'ORGANIZER', 'CUSTOMER'))
);

CREATE TABLE refresh_tokens (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL,
    family_id  UUID        NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    used_at    TIMESTAMP(6) WITH TIME ZONE,
    revoked_at TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);

CREATE TABLE events (
    id             UUID PRIMARY KEY,
    owner_id       UUID         NOT NULL,
    title          VARCHAR(200) NOT NULL,
    venue          VARCHAR(200) NOT NULL,
    starts_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    ends_at        TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    capacity       INTEGER      NOT NULL,
    reserved_seats INTEGER      NOT NULL,
    published      BOOLEAN      NOT NULL,
    version        BIGINT       NOT NULL,
    CONSTRAINT fk_events_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    CONSTRAINT ck_events_period CHECK (ends_at > starts_at),
    CONSTRAINT ck_events_capacity CHECK (capacity > 0),
    -- Catches wrong arithmetic. It does not replace the row lock: see ADR 0002.
    CONSTRAINT ck_events_no_oversell CHECK (reserved_seats >= 0 AND reserved_seats <= capacity)
);
CREATE INDEX ix_events_owner ON events (owner_id);
CREATE INDEX ix_events_published_starts ON events (published, starts_at);

CREATE TABLE reservations (
    id         UUID PRIMARY KEY,
    event_id   UUID        NOT NULL,
    user_id    UUID        NOT NULL,
    status     VARCHAR(20) NOT NULL,
    seats      INTEGER     NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_reservations_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT fk_reservations_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_reservations_status CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    CONSTRAINT ck_reservations_seats CHECK (seats > 0)
);
CREATE INDEX ix_reservations_event ON reservations (event_id);
CREATE INDEX ix_reservations_user ON reservations (user_id);
CREATE INDEX ix_reservations_status_expires ON reservations (status, expires_at);

CREATE TABLE idempotency_keys (
    id              UUID PRIMARY KEY,
    user_id         UUID          NOT NULL,
    idempotency_key VARCHAR(100)  NOT NULL,
    endpoint        VARCHAR(100)  NOT NULL,
    request_hash    VARCHAR(64)   NOT NULL,
    response_body   VARCHAR(4000),
    created_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at      TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_idempotency_keys UNIQUE (user_id, endpoint, idempotency_key),
    CONSTRAINT fk_idempotency_keys_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
CREATE INDEX ix_idempotency_keys_expires ON idempotency_keys (expires_at);

-- No foreign keys: audit rows must outlive what they describe.
CREATE TABLE audit_logs (
    id            UUID PRIMARY KEY,
    actor_id      UUID,
    action        VARCHAR(50) NOT NULL,
    resource_type VARCHAR(50) NOT NULL,
    resource_id   UUID,
    ip            VARCHAR(45),
    user_agent    VARCHAR(255),
    created_at    TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
CREATE INDEX ix_audit_logs_resource ON audit_logs (resource_type, resource_id);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_id);
