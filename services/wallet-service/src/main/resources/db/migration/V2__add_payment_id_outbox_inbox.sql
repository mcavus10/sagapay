ALTER TABLE wallet_hold
    ADD COLUMN payment_id UUID;

CREATE UNIQUE INDEX uq_wallet_hold_payment_id
    ON wallet_hold (payment_id)
    WHERE payment_id IS NOT NULL;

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

CREATE INDEX idx_wallet_outbox_unpublished
    ON outbox_event (created_at)
    WHERE published_at IS NULL;

CREATE TABLE inbox_event (
    event_id    UUID         PRIMARY KEY,
    event_type  VARCHAR(128) NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL
);
