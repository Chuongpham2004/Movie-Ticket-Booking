-- Notices for cancelled showtimes, with the same columns and rules as the ticket emails. A table of
-- its own keeps notification unchanged, so the previous release still runs after a rollback.
CREATE TABLE cancellation_email (LIKE notification INCLUDING ALL);
