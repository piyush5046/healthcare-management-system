ALTER TABLE appointment_waitlist
    ADD COLUMN offer_expires_at DATETIME(6),
    DROP CHECK chk_waitlist_status,
    ADD CONSTRAINT chk_waitlist_status CHECK (
        status IN ('WAITING', 'NOTIFIED', 'OFFERED', 'BOOKED', 'EXPIRED', 'CLOSED', 'WITHDRAWN')
    ),
    ADD INDEX idx_waitlist_offer_expiry (status, offer_expires_at);
