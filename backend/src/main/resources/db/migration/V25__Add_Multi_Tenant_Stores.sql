-- V25: Multi-tenant stores core isolation (MySQL)

CREATE TABLE IF NOT EXISTS stores (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    gst_number VARCHAR(20),
    contact_email VARCHAR(100),
    contact_phone VARCHAR(20),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

INSERT IGNORE INTO stores (id, code, name, is_active, created_at, updated_at)
VALUES (1, 'DEFAULT', 'Default Store', TRUE, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6));

-- 1. users (nullable so platform SUPER_ADMIN has store_id = NULL)
-- MySQL commits DDL even when a later statement in this migration fails. Guard the
-- first steps so a repaired/retried V25 can resume after a partial deployment.
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = 'store_id') = 0,
    'ALTER TABLE users ADD COLUMN store_id BIGINT NULL',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;
UPDATE users SET store_id = 1 WHERE store_id IS NULL;
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.referential_constraints
      WHERE constraint_schema = DATABASE() AND table_name = 'users' AND constraint_name = 'fk_users_store') = 0,
    'ALTER TABLE users ADD CONSTRAINT fk_users_store FOREIGN KEY (store_id) REFERENCES stores(id)',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'users' AND index_name = 'idx_users_store_id') = 0,
    'CREATE INDEX idx_users_store_id ON users(store_id)',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- 2. system_settings (1 row per store)
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'system_settings' AND column_name = 'store_id') = 0,
    'ALTER TABLE system_settings ADD COLUMN store_id BIGINT NULL',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;
UPDATE system_settings SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE system_settings MODIFY COLUMN store_id BIGINT NOT NULL;
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.referential_constraints
      WHERE constraint_schema = DATABASE() AND table_name = 'system_settings' AND constraint_name = 'fk_system_settings_store') = 0,
    'ALTER TABLE system_settings ADD CONSTRAINT fk_system_settings_store FOREIGN KEY (store_id) REFERENCES stores(id)',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Before V25 the application read and updated the lowest-ID settings row.
-- Retain that effective row so legacy duplicates cannot block the new invariant.
DELETE FROM system_settings
WHERE id NOT IN (
    SELECT id FROM (
        SELECT MIN(id) AS id
        FROM system_settings
        GROUP BY store_id
    ) AS retained_store_settings
);
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'system_settings' AND index_name = 'uk_system_settings_store') = 0,
    'ALTER TABLE system_settings ADD CONSTRAINT uk_system_settings_store UNIQUE (store_id)',
    'SELECT 1'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- 3. brands
ALTER TABLE brands ADD COLUMN store_id BIGINT NULL;
UPDATE brands SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE brands MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE brands ADD CONSTRAINT fk_brands_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_brands_store_id ON brands(store_id);
ALTER TABLE brands DROP INDEX name;
ALTER TABLE brands ADD CONSTRAINT uk_brands_store_name UNIQUE (store_id, name);

-- 4. categories
ALTER TABLE categories ADD COLUMN store_id BIGINT NULL;
UPDATE categories SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE categories MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE categories ADD CONSTRAINT fk_categories_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_categories_store_id ON categories(store_id);
ALTER TABLE categories DROP INDEX name;
ALTER TABLE categories ADD CONSTRAINT uk_categories_store_name UNIQUE (store_id, name);

-- 5. products
ALTER TABLE products ADD COLUMN store_id BIGINT NULL;
UPDATE products SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE products MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE products ADD CONSTRAINT fk_products_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_products_store_id ON products(store_id);
ALTER TABLE products DROP INDEX sku;
ALTER TABLE products DROP INDEX uk_products_barcode;
ALTER TABLE products ADD CONSTRAINT uk_products_store_sku UNIQUE (store_id, sku);
ALTER TABLE products ADD CONSTRAINT uk_products_store_barcode UNIQUE (store_id, barcode);

-- 6. catalog_versions
ALTER TABLE catalog_versions ADD COLUMN store_id BIGINT NULL;
UPDATE catalog_versions SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE catalog_versions MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE catalog_versions ADD CONSTRAINT fk_catalog_versions_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_catalog_versions_store_id ON catalog_versions(store_id);

-- 7. catalog_import_jobs
ALTER TABLE catalog_import_jobs ADD COLUMN store_id BIGINT NULL;
UPDATE catalog_import_jobs SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE catalog_import_jobs MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE catalog_import_jobs ADD CONSTRAINT fk_catalog_import_jobs_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_catalog_import_jobs_store_id ON catalog_import_jobs(store_id);

-- 8. customers
ALTER TABLE customers ADD COLUMN store_id BIGINT NULL;
UPDATE customers SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE customers MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE customers ADD CONSTRAINT fk_customers_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_customers_store_id ON customers(store_id);
ALTER TABLE customers DROP INDEX uk_customers_phone_number;
ALTER TABLE customers DROP INDEX email;
ALTER TABLE customers ADD CONSTRAINT uk_customers_store_phone UNIQUE (store_id, phone_number);
ALTER TABLE customers ADD CONSTRAINT uk_customers_store_email UNIQUE (store_id, email);

-- 9. distributors
ALTER TABLE distributors ADD COLUMN store_id BIGINT NULL;
UPDATE distributors SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE distributors MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE distributors ADD CONSTRAINT fk_distributors_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_distributors_store_id ON distributors(store_id);
ALTER TABLE distributors DROP INDEX email;
ALTER TABLE distributors ADD CONSTRAINT uk_distributors_store_email UNIQUE (store_id, email);

-- 10. quotations
ALTER TABLE quotations ADD COLUMN store_id BIGINT NULL;
UPDATE quotations SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE quotations MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE quotations ADD CONSTRAINT fk_quotations_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_quotations_store_id ON quotations(store_id);
ALTER TABLE quotations DROP INDEX quotation_number;
ALTER TABLE quotations ADD CONSTRAINT uk_quotations_store_number UNIQUE (store_id, quotation_number);

-- 11. orders
ALTER TABLE orders ADD COLUMN store_id BIGINT NULL;
UPDATE orders SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE orders MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE orders ADD CONSTRAINT fk_orders_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_orders_store_id ON orders(store_id);
ALTER TABLE orders DROP INDEX order_number;
ALTER TABLE orders ADD CONSTRAINT uk_orders_store_number UNIQUE (store_id, order_number);

-- 12. payments
ALTER TABLE payments ADD COLUMN store_id BIGINT NULL;
UPDATE payments SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE payments MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE payments ADD CONSTRAINT fk_payments_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_payments_store_id ON payments(store_id);
ALTER TABLE payments DROP INDEX payment_number;
ALTER TABLE payments ADD CONSTRAINT uk_payments_store_number UNIQUE (store_id, payment_number);

-- 13. purchase_orders
ALTER TABLE purchase_orders ADD COLUMN store_id BIGINT NULL;
UPDATE purchase_orders SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE purchase_orders MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE purchase_orders ADD CONSTRAINT fk_purchase_orders_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_purchase_orders_store_id ON purchase_orders(store_id);
ALTER TABLE purchase_orders DROP INDEX po_number;
ALTER TABLE purchase_orders ADD CONSTRAINT uk_purchase_orders_store_number UNIQUE (store_id, po_number);

-- 14. distributor_payments
ALTER TABLE distributor_payments ADD COLUMN store_id BIGINT NULL;
UPDATE distributor_payments SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE distributor_payments MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE distributor_payments ADD CONSTRAINT fk_distributor_payments_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_distributor_payments_store_id ON distributor_payments(store_id);
ALTER TABLE distributor_payments DROP INDEX payment_number;
ALTER TABLE distributor_payments ADD CONSTRAINT uk_distributor_payments_store_number UNIQUE (store_id, payment_number);

-- 15. audit_logs
ALTER TABLE audit_logs ADD COLUMN store_id BIGINT NULL;
UPDATE audit_logs SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE audit_logs MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE audit_logs ADD CONSTRAINT fk_audit_logs_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_audit_logs_store_id ON audit_logs(store_id);

-- 16. notification_dispatch_logs
ALTER TABLE notification_dispatch_logs ADD COLUMN store_id BIGINT NULL;
UPDATE notification_dispatch_logs SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE notification_dispatch_logs MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE notification_dispatch_logs ADD CONSTRAINT fk_notification_dispatch_logs_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_notification_dispatch_logs_store_id ON notification_dispatch_logs(store_id);

-- 17. reminder_logs
ALTER TABLE reminder_logs ADD COLUMN store_id BIGINT NULL;
UPDATE reminder_logs SET store_id = 1 WHERE store_id IS NULL;
ALTER TABLE reminder_logs MODIFY COLUMN store_id BIGINT NOT NULL;
ALTER TABLE reminder_logs ADD CONSTRAINT fk_reminder_logs_store FOREIGN KEY (store_id) REFERENCES stores(id);
CREATE INDEX idx_reminder_logs_store_id ON reminder_logs(store_id);
