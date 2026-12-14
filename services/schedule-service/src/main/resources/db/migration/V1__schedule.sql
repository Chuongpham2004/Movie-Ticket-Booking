CREATE EXTENSION IF NOT EXISTS btree_gist;

-- Names are copies taken when the showtime was created.
CREATE TABLE showtime (
    id           UUID PRIMARY KEY,
    movie_id     UUID        NOT NULL,
    movie_title  TEXT        NOT NULL,
    cinema_id    UUID        NOT NULL,
    cinema_name  TEXT        NOT NULL,
    room_id      UUID        NOT NULL,
    room_name    TEXT        NOT NULL,
    starts_at    TIMESTAMPTZ NOT NULL,
    ends_at      TIMESTAMPTZ NOT NULL,
    room_free_at TIMESTAMPTZ NOT NULL,
    status       TEXT        NOT NULL CHECK (status IN ('SCHEDULED', 'CANCELLED')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (starts_at < ends_at AND ends_at <= room_free_at),
    -- Enforced by the database, so two administrators saving at once cannot double-book a room.
    CONSTRAINT showtime_room_free EXCLUDE USING gist (
        room_id WITH =, tstzrange(starts_at, room_free_at) WITH &&
    ) WHERE (status = 'SCHEDULED')
);

CREATE INDEX showtime_starts_at ON showtime (starts_at);
CREATE INDEX showtime_movie ON showtime (movie_id, starts_at);

CREATE TABLE showtime_price (
    showtime_id UUID   NOT NULL REFERENCES showtime (id) ON DELETE CASCADE,
    seat_type   TEXT   NOT NULL,
    amount      BIGINT NOT NULL CHECK (amount > 0),
    PRIMARY KEY (showtime_id, seat_type)
);
