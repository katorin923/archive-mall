CREATE TABLE IF NOT EXISTS mall_outbox (
    event_id VARCHAR(64) PRIMARY KEY,
    order_no VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    claim_token CHAR(36),
    last_error VARCHAR(255),
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    sent_at TIMESTAMP(6),
    INDEX outbox_dispatch (status, next_retry_at),
    UNIQUE KEY outbox_order (order_no)
) ENGINE=InnoDB;
