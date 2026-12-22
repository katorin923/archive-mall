CREATE TABLE IF NOT EXISTS mall_order (
    order_no VARCHAR(64) PRIMARY KEY,
    account_id BIGINT NOT NULL,
    request_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash CHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    total_amount DECIMAL(24,2) NOT NULL,
    freight DECIMAL(12,2) NOT NULL,
    recipient VARCHAR(64) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    region VARCHAR(128) NOT NULL,
    detail VARCHAR(255) NOT NULL,
    carrier VARCHAR(80),
    tracking_no VARCHAR(120),
    closing_started_at TIMESTAMP(6),
    next_retry_at TIMESTAMP(6),
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE (account_id, request_id),
    INDEX (status, expires_at),
    INDEX (status, next_retry_at),
    INDEX (account_id, created_at),
    FOREIGN KEY (account_id) REFERENCES mall_account(id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS mall_order_item (
    order_no VARCHAR(64) NOT NULL,
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    unit_price DECIMAL(12,2) NOT NULL,
    quantity INT NOT NULL,
    PRIMARY KEY (order_no, product_id),
    INDEX (product_id),
    FOREIGN KEY (order_no) REFERENCES mall_order(order_no),
    FOREIGN KEY (product_id) REFERENCES mall_sku(product_id),
    CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;
