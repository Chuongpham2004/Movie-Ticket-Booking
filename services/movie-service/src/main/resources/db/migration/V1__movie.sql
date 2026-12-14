CREATE TABLE genre (
    code TEXT PRIMARY KEY,
    name TEXT NOT NULL UNIQUE
);

INSERT INTO genre (code, name) VALUES
    ('ACTION', 'Hành động'),
    ('ANIMATION', 'Hoạt hình'),
    ('COMEDY', 'Hài'),
    ('DRAMA', 'Chính kịch'),
    ('HORROR', 'Kinh dị'),
    ('ROMANCE', 'Lãng mạn'),
    ('SCI_FI', 'Khoa học viễn tưởng');

CREATE TABLE movie (
    id               UUID PRIMARY KEY,
    title            TEXT        NOT NULL,
    description      TEXT        NOT NULL DEFAULT '',
    duration_minutes INT         NOT NULL CHECK (duration_minutes BETWEEN 1 AND 600),
    age_rating       TEXT        NOT NULL CHECK (age_rating IN ('P', 'K', 'T13', 'T16', 'T18')),
    release_date     DATE        NOT NULL,
    status           TEXT        NOT NULL CHECK (status IN ('COMING_SOON', 'NOW_SHOWING', 'ENDED')),
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX movie_status_release ON movie (status, release_date DESC);

CREATE TABLE movie_genre (
    movie_id   UUID NOT NULL REFERENCES movie (id) ON DELETE CASCADE,
    genre_code TEXT NOT NULL REFERENCES genre (code),
    PRIMARY KEY (movie_id, genre_code)
);

CREATE INDEX movie_genre_code ON movie_genre (genre_code);
