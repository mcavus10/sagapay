CREATE TABLE journal_entry (
    id                UUID        PRIMARY KEY,
    type              VARCHAR(32) NOT NULL CHECK (type IN ('WALLET_TOP_UP', 'REVERSAL')),
    payment_id        UUID        NOT NULL,
    reversed_entry_id UUID        REFERENCES journal_entry (id),
    recorded_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_journal_entry_payment_type UNIQUE (payment_id, type),
    CONSTRAINT uq_journal_entry_reversed UNIQUE (reversed_entry_id)
);

CREATE TABLE journal_line (
    id               UUID          PRIMARY KEY,
    entry_id         UUID          NOT NULL REFERENCES journal_entry (id),
    account_category VARCHAR(32)   NOT NULL,
    wallet_id        UUID,
    side             VARCHAR(6)    NOT NULL CHECK (side IN ('DEBIT', 'CREDIT')),
    amount           NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency         VARCHAR(3)    NOT NULL,
    CONSTRAINT chk_journal_line_account CHECK (
        (account_category = 'CUSTOMER_WALLET' AND wallet_id IS NOT NULL)
        OR (account_category = 'PSP_RECEIVABLE' AND wallet_id IS NULL)
    )
);

CREATE INDEX idx_journal_line_entry_id ON journal_line (entry_id);
CREATE INDEX idx_journal_line_account ON journal_line (account_category, wallet_id, currency);

CREATE OR REPLACE FUNCTION forbid_journal_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Journal records are immutable and cannot be updated or deleted';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_journal_entry_immutable
    BEFORE UPDATE OR DELETE ON journal_entry
    FOR EACH ROW EXECUTE FUNCTION forbid_journal_mutation();

CREATE TRIGGER trg_journal_line_immutable
    BEFORE UPDATE OR DELETE ON journal_line
    FOR EACH ROW EXECUTE FUNCTION forbid_journal_mutation();

CREATE OR REPLACE FUNCTION verify_journal_entry_balanced()
RETURNS TRIGGER AS $$
DECLARE
    target_entry_id UUID;
    line_count INTEGER;
    currency_count INTEGER;
    debit_total NUMERIC(19,4);
    credit_total NUMERIC(19,4);
BEGIN
    IF TG_TABLE_NAME = 'journal_entry' THEN
        target_entry_id := NEW.id;
    ELSE
        target_entry_id := NEW.entry_id;
    END IF;

    SELECT
        COUNT(*),
        COUNT(DISTINCT currency),
        COALESCE(SUM(CASE WHEN side = 'DEBIT' THEN amount ELSE 0 END), 0),
        COALESCE(SUM(CASE WHEN side = 'CREDIT' THEN amount ELSE 0 END), 0)
    INTO line_count, currency_count, debit_total, credit_total
    FROM journal_line
    WHERE entry_id = target_entry_id;

    IF line_count < 2 THEN
        RAISE EXCEPTION 'Journal entry % must have at least 2 lines, found %', target_entry_id, line_count;
    END IF;

    IF currency_count <> 1 THEN
        RAISE EXCEPTION 'Journal entry % must use exactly one currency', target_entry_id;
    END IF;

    IF debit_total <> credit_total THEN
        RAISE EXCEPTION 'Journal entry % is unbalanced: debit=% credit=%', target_entry_id, debit_total, credit_total;
    END IF;

    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_journal_entry_balanced
    AFTER INSERT ON journal_entry
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verify_journal_entry_balanced();

CREATE CONSTRAINT TRIGGER trg_journal_line_balanced
    AFTER INSERT ON journal_line
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION verify_journal_entry_balanced();
