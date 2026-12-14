CREATE TABLE payment (
    id         UUID PRIMARY KEY,
    -- One payment per booking, so a booking can never be charged twice.
    booking_id UUID        NOT NULL UNIQUE,
    user_id    UUID        NOT NULL,
    amount     BIGINT      NOT NULL CHECK (amount > 0),
    status     TEXT        NOT NULL
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'REFUNDED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
