CREATE TABLE IF NOT EXISTS mall_payment (
    merchant_no VARCHAR(64) PRIMARY KEY,
    order_no VARCHAR(64) NOT NULL UNIQUE,
    channel VARCHAR(32) NOT NULL,
    amount DECIMAL(24,2) NOT NULL,
    currency CHAR(3) NOT NULL,
    status VARCHAR(16) NOT NULL,
    channel_no VARCHAR(128) NULL,
    paid_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (channel, channel_no),
    FOREIGN KEY (order_no) REFERENCES mall_order(order_no)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS mall_refund (
    refund_no VARCHAR(64) PRIMARY KEY,
    merchant_no VARCHAR(64) NOT NULL UNIQUE,
    amount DECIMAL(24,2) NOT NULL,
    currency CHAR(3) NOT NULL,
    reason VARCHAR(32) NOT NULL,
    release_locked BOOLEAN NOT NULL,
    status VARCHAR(16) NOT NULL,
    channel_refund_no VARCHAR(128) NULL,
    next_retry_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX mall_refund_retry_idx (status, next_retry_at),
    FOREIGN KEY (merchant_no) REFERENCES mall_payment(merchant_no)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

-- Durable counterpart of the development cashier. A closed merchant number cannot be reopened.
CREATE TABLE IF NOT EXISTS mall_test_charge (
    merchant_no VARCHAR(64) PRIMARY KEY,
    amount DECIMAL(24,2) NOT NULL,
    currency CHAR(3) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    channel_no VARCHAR(128) NULL,
    paid_at TIMESTAMP(6) NULL,
    refund_no VARCHAR(64) NULL
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
