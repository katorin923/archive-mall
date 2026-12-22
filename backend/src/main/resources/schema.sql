-- 账号表的用户名唯一，登录时按用户名取密码哈希，业务表用数字主键关联账号。
CREATE TABLE IF NOT EXISTS mall_account (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    bound_phone VARCHAR(20) NULL,
    bound_email VARCHAR(254) NULL,
    role VARCHAR(12) NOT NULL DEFAULT 'customer',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    display_name VARCHAR(64) NULL,
    session_version BIGINT NOT NULL DEFAULT 0
);

-- 建表语句也会在旧库上运行，只为已有账号表补上缺少的绑定字段。
SET @missing_contacts = (
    SELECT CONCAT_WS(', ',
        IF(COUNT(CASE WHEN COLUMN_NAME = 'bound_phone' THEN 1 END) = 0, 'ADD COLUMN bound_phone VARCHAR(20) NULL', NULL),
        IF(COUNT(CASE WHEN COLUMN_NAME = 'bound_email' THEN 1 END) = 0, 'ADD COLUMN bound_email VARCHAR(254) NULL', NULL))
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mall_account'
);
SET @contact_sql = IF(@missing_contacts = '', 'SELECT 1', CONCAT('ALTER TABLE mall_account ', @missing_contacts));
PREPARE migrate_contacts FROM @contact_sql;
EXECUTE migrate_contacts;
DEALLOCATE PREPARE migrate_contacts;

-- 仅增补缺失字段，保留已有身份、账号状态与密码。
SET @account_columns = (
    SELECT CONCAT_WS(', ',
        IF(SUM(COLUMN_NAME = 'role') = 0, 'ADD COLUMN role VARCHAR(12) NOT NULL DEFAULT ''customer''', NULL),
        IF(SUM(COLUMN_NAME = 'enabled') = 0, 'ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT TRUE', NULL),
        IF(SUM(COLUMN_NAME = 'display_name') = 0, 'ADD COLUMN display_name VARCHAR(64) NULL', NULL),
        IF(SUM(COLUMN_NAME = 'session_version') = 0, 'ADD COLUMN session_version BIGINT NOT NULL DEFAULT 0', NULL))
    FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mall_account'
);
SET @account_sql = IF(@account_columns = '', 'SELECT 1', CONCAT('ALTER TABLE mall_account ', @account_columns));
PREPARE migrate_account FROM @account_sql;
EXECUTE migrate_account;
DEALLOCATE PREPARE migrate_account;
UPDATE mall_account SET role = 'customer' WHERE role IS NULL OR role = '';

-- 每条地址归属一个账号。收货电话按地址保存，账号删除时一并清理地址。
CREATE TABLE IF NOT EXISTS mall_address (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    account_id BIGINT NOT NULL,
    recipient VARCHAR(64) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    region VARCHAR(128) NOT NULL,
    detail VARCHAR(255) NOT NULL,
    preferred BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (account_id) REFERENCES mall_account(id) ON DELETE CASCADE
) DEFAULT CHARACTER SET utf8mb4;

-- 旧版地址表可能缺少首选标记，先补列，再为已有地址初始化首选项。
SET @preferred_sql = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mall_address' AND COLUMN_NAME = 'preferred'
), 'SELECT 1', 'ALTER TABLE mall_address ADD COLUMN preferred BOOLEAN NOT NULL DEFAULT FALSE');
PREPARE migrate_preferred FROM @preferred_sql;
EXECUTE migrate_preferred;
DEALLOCATE PREPARE migrate_preferred;

-- 旧地址簿以第一条地址作为首选，已经选过的账号保留原选择。
UPDATE mall_address a JOIN (
    SELECT MIN(id) AS first_id FROM mall_address GROUP BY account_id HAVING MAX(preferred) = 0
) missing ON a.id = missing.first_id SET a.preferred = TRUE;

-- 商品 ID 使用 MongoDB 主键的十六进制文本，联合主键保证一个账号对同一商品只收藏一次。
CREATE TABLE IF NOT EXISTS mall_favorite (
    account_id BIGINT NOT NULL,
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (account_id, product_id),
    FOREIGN KEY (account_id) REFERENCES mall_account(id) ON DELETE CASCADE
);

-- 同一账号下每种商品只保存一条明细，重复加袋时在这一行累加件数。
CREATE TABLE IF NOT EXISTS mall_bag_item (
    account_id BIGINT NOT NULL,
    product_id CHAR(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    quantity INT NOT NULL DEFAULT 1,
    PRIMARY KEY (account_id, product_id),
    FOREIGN KEY (account_id) REFERENCES mall_account(id) ON DELETE CASCADE,
    CHECK (quantity > 0)
);
