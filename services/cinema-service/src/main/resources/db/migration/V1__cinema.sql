CREATE TABLE cinema (
    id      UUID PRIMARY KEY,
    name    TEXT NOT NULL UNIQUE,
    address TEXT NOT NULL,
    city    TEXT NOT NULL
);

CREATE INDEX cinema_city ON cinema (lower(city));

CREATE TABLE room (
    id        UUID PRIMARY KEY,
    cinema_id UUID NOT NULL REFERENCES cinema (id),
    name      TEXT NOT NULL,
    UNIQUE (cinema_id, name)
);

CREATE TABLE seat (
    id        UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    room_id   UUID NOT NULL REFERENCES room (id),
    row_label TEXT NOT NULL,
    number    INT  NOT NULL CHECK (number > 0),
    type      TEXT NOT NULL CHECK (type IN ('STANDARD', 'VIP', 'COUPLE')),
    UNIQUE (room_id, row_label, number)
);
