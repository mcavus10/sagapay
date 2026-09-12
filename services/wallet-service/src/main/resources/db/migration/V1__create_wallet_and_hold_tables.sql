CREATE TABLE wallet (
    id             UUID          PRIMARY KEY,
    currency       VARCHAR(3)    NOT NULL,
    balance        NUMERIC(19,4) NOT NULL CHECK (balance >= 0),
    pending_credit NUMERIC(19,4) NOT NULL CHECK (pending_credit >= 0),
    version        BIGINT        NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL
);

CREATE TABLE wallet_hold (
    id         UUID          PRIMARY KEY,
    wallet_id  UUID          NOT NULL REFERENCES wallet (id),
    amount     NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency   VARCHAR(3)    NOT NULL,
    status     VARCHAR(16)   NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL
);
