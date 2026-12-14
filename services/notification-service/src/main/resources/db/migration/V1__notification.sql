CREATE TABLE notification (
    id              UUID PRIMARY KEY,
    -- One ticket email per booking.
    booking_id      UUID        NOT NULL UNIQUE,
    correlation_id  TEXT,
    recipient       TEXT        NOT NULL,
    subject         TEXT        NOT NULL,
    body            TEXT        NOT NULL,
    status          TEXT        NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts        INT         NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ
);

CREATE INDEX notification_pending ON notification (next_attempt_at) WHERE status = 'PENDING';
