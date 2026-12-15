-- schedule-service cancelled the showtime: nothing more is sold and every booking is undone.
ALTER TABLE showtime ADD COLUMN cancelled BOOLEAN NOT NULL DEFAULT false;

ALTER TABLE booking DROP CONSTRAINT booking_status_check;
ALTER TABLE booking ADD CONSTRAINT booking_status_check
    CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'PAYMENT_FAILED', 'EXPIRED', 'CANCELLED'));
