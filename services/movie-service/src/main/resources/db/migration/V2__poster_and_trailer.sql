-- Both optional, so the previous release keeps working after a rollback.
ALTER TABLE movie ADD COLUMN poster_url TEXT;
ALTER TABLE movie ADD COLUMN trailer_url TEXT;
