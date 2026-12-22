CREATE TABLE IF NOT EXISTS mall_sku (
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    unit_price DECIMAL(12,2) NOT NULL DEFAULT 0,
    status VARCHAR(12) NOT NULL DEFAULT 'draft',
    on_hand BIGINT NOT NULL DEFAULT 0,
    locked BIGINT NOT NULL DEFAULT 0,
    deleted_at DATETIME(6) NULL,
    deleted_by BIGINT NULL,
    deleted_by_name VARCHAR(128) NULL,
    management_revision BIGINT NOT NULL DEFAULT 0,
    CHECK (on_hand >= locked AND locked >= 0),
    CHECK (unit_price >= 0 AND status IN ('draft','listed','unlisted')),
    INDEX mall_sku_listing(status,deleted_at,unit_price)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS mall_stock_flow (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action VARCHAR(24) NOT NULL,
    business_no VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    quantity BIGINT NOT NULL,
    actor_id BIGINT NULL,
    actor_name VARCHAR(128) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY mall_stock_once(product_id,action,business_no),
    INDEX mall_stock_business(business_no),
    FOREIGN KEY (product_id) REFERENCES mall_sku(product_id),
    CHECK (quantity > 0)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS mall_sku_audit (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    action VARCHAR(24) NOT NULL,
    actor_id BIGINT NOT NULL,
    actor_name VARCHAR(128) NOT NULL,
    price DECIMAL(12,2) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (product_id) REFERENCES mall_sku(product_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE IF NOT EXISTS mall_inventory_migration (
    id INTEGER PRIMARY KEY,
    completed BOOLEAN NOT NULL DEFAULT FALSE
) ENGINE=InnoDB;
INSERT INTO mall_inventory_migration (id,completed) VALUES (1,FALSE) ON DUPLICATE KEY UPDATE id=1;
