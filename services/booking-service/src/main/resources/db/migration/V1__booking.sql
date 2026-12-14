-- Local copy of what schedule-service published, so selling seats needs no other service.
CREATE TABLE showtime (
    id          UUID PRIMARY KEY,
    movie_title TEXT        NOT NULL,
    cinema_name TEXT        NOT NULL,
    room_name   TEXT        NOT NULL,
    starts_at   TIMESTAMPTZ NOT NULL
);

CREATE TABLE booking (
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL,
    user_email   TEXT        NOT NULL,
    showtime_id  UUID        NOT NULL REFERENCES showtime (id),
    -- What the customer sees.
    status       TEXT        NOT NULL
        CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'PAYMENT_FAILED', 'EXPIRED')),
    -- Where the saga is.
    saga_state   TEXT        NOT NULL
        CHECK (saga_state IN ('AWAITING_PAYMENT', 'COMPLETED', 'RELEASED', 'REFUNDING', 'COMPENSATED')),
    total_amount BIGINT      NOT NULL CHECK (total_amount > 0),
    ticket_code  TEXT UNIQUE,
    expires_at   TIMESTAMPTZ NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX booking_user ON booking (user_id, created_at DESC);
CREATE INDEX booking_pending ON booking (expires_at) WHERE status = 'PENDING_PAYMENT';

-- One row per seat and showtime. The primary key is why a seat cannot be sold twice.
CREATE TABLE showtime_seat (
    showtime_id UUID   NOT NULL REFERENCES showtime (id),
    seat_id     UUID   NOT NULL,
    row_label   TEXT   NOT NULL,
    number      INT    NOT NULL,
    type        TEXT   NOT NULL,
    price       BIGINT NOT NULL,
    status      TEXT   NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED')),
    booking_id  UUID REFERENCES booking (id),
    PRIMARY KEY (showtime_id, seat_id),
    CHECK ((status = 'AVAILABLE') = (booking_id IS NULL))
);

CREATE INDEX showtime_seat_booking ON showtime_seat (booking_id) WHERE booking_id IS NOT NULL;

-- Seats as bought; kept after the seats themselves are released.
CREATE TABLE booking_seat (
    booking_id UUID   NOT NULL REFERENCES booking (id),
    seat_id    UUID   NOT NULL,
    label      TEXT   NOT NULL,
    type       TEXT   NOT NULL,
    price      BIGINT NOT NULL,
    PRIMARY KEY (booking_id, seat_id)
);

CREATE TABLE idempotency_key (
    user_id      UUID        NOT NULL,
    key          TEXT        NOT NULL,
    request TEXT        NOT NULL,
    booking_id   UUID        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);
