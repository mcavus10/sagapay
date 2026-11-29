CREATE TABLE payment_order (
    id              UUID          PRIMARY KEY,
    wallet_id       UUID          NOT NULL,
    amount          NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency        VARCHAR(3)    NOT NULL,
    card_token      VARCHAR(128)  NOT NULL,
    idempotency_key VARCHAR(128)  NOT NULL UNIQUE,
    status          VARCHAR(32)   NOT NULL,
    failure_reason  TEXT,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    version         BIGINT        NOT NULL
);

CREATE TABLE saga_instance (
    id               UUID          PRIMARY KEY,
    payment_id       UUID          NOT NULL UNIQUE REFERENCES payment_order (id),
    wallet_id        UUID          NOT NULL,
    amount           NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency         VARCHAR(3)    NOT NULL,
    card_token       VARCHAR(128)  NOT NULL,
    idempotency_key  VARCHAR(128)  NOT NULL,
    state            VARCHAR(40)   NOT NULL,
    hold_id          UUID,
    psp_charge_id    UUID,
    psp_refund_id    UUID,
    ledger_entry_id  UUID,
    failure_reason   TEXT,
    retry_count      INTEGER       NOT NULL,
    max_retries      INTEGER       NOT NULL,
    step_deadline_at TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL,
    updated_at       TIMESTAMPTZ   NOT NULL,
    version          BIGINT        NOT NULL
);

CREATE INDEX idx_saga_instance_deadline
    ON saga_instance (step_deadline_at)
    WHERE step_deadline_at IS NOT NULL;

CREATE INDEX idx_saga_instance_state ON saga_instance (state);

CREATE TABLE saga_step (
    id          UUID        PRIMARY KEY,
    saga_id     UUID        NOT NULL REFERENCES saga_instance (id),
    step_name   VARCHAR(40) NOT NULL,
    status      VARCHAR(24) NOT NULL,
    detail      TEXT,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_saga_step_saga_id ON saga_step (saga_id, occurred_at);

CREATE TABLE outbox_event (
    id             UUID         PRIMARY KEY,
    aggregate_type VARCHAR(64)  NOT NULL,
    aggregate_id   UUID         NOT NULL,
    event_type     VARCHAR(128) NOT NULL,
    topic          VARCHAR(128) NOT NULL,
    message_key    VARCHAR(128) NOT NULL,
    payload        TEXT         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INTEGER      NOT NULL DEFAULT 0,
    last_error     TEXT
);

CREATE INDEX idx_payment_outbox_unpublished
    ON outbox_event (created_at)
    WHERE published_at IS NULL;

CREATE TABLE inbox_event (
    event_id    UUID         PRIMARY KEY,
    event_type  VARCHAR(128) NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL
);

CREATE TABLE dead_letter_message (
    id              UUID         PRIMARY KEY,
    source_topic    VARCHAR(128) NOT NULL,
    dlq_topic       VARCHAR(128) NOT NULL,
    message_key     VARCHAR(128),
    event_type      VARCHAR(128),
    payload         TEXT         NOT NULL,
    exception_class VARCHAR(255),
    error_message   TEXT,
    status          VARCHAR(32)  NOT NULL,
    received_at     TIMESTAMPTZ  NOT NULL,
    replayed_at     TIMESTAMPTZ
);

CREATE INDEX idx_dead_letter_status ON dead_letter_message (status, received_at);
