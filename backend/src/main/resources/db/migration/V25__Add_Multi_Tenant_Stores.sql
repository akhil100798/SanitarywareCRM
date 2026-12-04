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

-- Tables 3-17: every DDL operation is guarded so V25 can resume after a partial MySQL/TiDB run.

-- brands
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'brands' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `brands` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `brands` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `brands` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'brands' AND constraint_name = 'fk_brands_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `brands` ADD CONSTRAINT `fk_brands_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'brands' AND index_name = 'idx_brands_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_brands_store_id` ON `brands` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `brands`.`name`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'brands'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'name'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `brands` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'brands' AND index_name = 'uk_brands_store_name') > 0,
    'SELECT 1',
    'ALTER TABLE `brands` ADD CONSTRAINT `uk_brands_store_name` UNIQUE (store_id, name)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- categories
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'categories' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `categories` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `categories` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `categories` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'categories' AND constraint_name = 'fk_categories_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `categories` ADD CONSTRAINT `fk_categories_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'categories' AND index_name = 'idx_categories_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_categories_store_id` ON `categories` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `categories`.`name`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'categories'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'name'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `categories` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'categories' AND index_name = 'uk_categories_store_name') > 0,
    'SELECT 1',
    'ALTER TABLE `categories` ADD CONSTRAINT `uk_categories_store_name` UNIQUE (store_id, name)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- products
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'products' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `products` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `products` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `products` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'products' AND constraint_name = 'fk_products_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `products` ADD CONSTRAINT `fk_products_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'products' AND index_name = 'idx_products_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_products_store_id` ON `products` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `products`.`sku`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'products'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'sku'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `products` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'products' AND index_name = 'uk_products_store_sku') > 0,
    'SELECT 1',
    'ALTER TABLE `products` ADD CONSTRAINT `uk_products_store_sku` UNIQUE (store_id, sku)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `products`.`barcode`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'products'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'barcode'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `products` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'products' AND index_name = 'uk_products_store_barcode') > 0,
    'SELECT 1',
    'ALTER TABLE `products` ADD CONSTRAINT `uk_products_store_barcode` UNIQUE (store_id, barcode)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- catalog_versions
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'catalog_versions' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `catalog_versions` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `catalog_versions` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `catalog_versions` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'catalog_versions' AND constraint_name = 'fk_catalog_versions_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `catalog_versions` ADD CONSTRAINT `fk_catalog_versions_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'catalog_versions' AND index_name = 'idx_catalog_versions_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_catalog_versions_store_id` ON `catalog_versions` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- catalog_import_jobs
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'catalog_import_jobs' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `catalog_import_jobs` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `catalog_import_jobs` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `catalog_import_jobs` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'catalog_import_jobs' AND constraint_name = 'fk_catalog_import_jobs_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `catalog_import_jobs` ADD CONSTRAINT `fk_catalog_import_jobs_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'catalog_import_jobs' AND index_name = 'idx_catalog_import_jobs_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_catalog_import_jobs_store_id` ON `catalog_import_jobs` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- customers
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'customers' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `customers` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `customers` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `customers` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'customers' AND constraint_name = 'fk_customers_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `customers` ADD CONSTRAINT `fk_customers_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'customers' AND index_name = 'idx_customers_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_customers_store_id` ON `customers` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `customers`.`phone_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'customers'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'phone_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `customers` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'customers' AND index_name = 'uk_customers_store_phone') > 0,
    'SELECT 1',
    'ALTER TABLE `customers` ADD CONSTRAINT `uk_customers_store_phone` UNIQUE (store_id, phone_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `customers`.`email`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'customers'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'email'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `customers` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'customers' AND index_name = 'uk_customers_store_email') > 0,
    'SELECT 1',
    'ALTER TABLE `customers` ADD CONSTRAINT `uk_customers_store_email` UNIQUE (store_id, email)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- distributors
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'distributors' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `distributors` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `distributors` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `distributors` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'distributors' AND constraint_name = 'fk_distributors_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `distributors` ADD CONSTRAINT `fk_distributors_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'distributors' AND index_name = 'idx_distributors_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_distributors_store_id` ON `distributors` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `distributors`.`email`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'distributors'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'email'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `distributors` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'distributors' AND index_name = 'uk_distributors_store_email') > 0,
    'SELECT 1',
    'ALTER TABLE `distributors` ADD CONSTRAINT `uk_distributors_store_email` UNIQUE (store_id, email)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- quotations
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'quotations' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `quotations` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `quotations` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `quotations` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'quotations' AND constraint_name = 'fk_quotations_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `quotations` ADD CONSTRAINT `fk_quotations_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'quotations' AND index_name = 'idx_quotations_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_quotations_store_id` ON `quotations` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `quotations`.`quotation_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'quotations'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'quotation_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `quotations` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'quotations' AND index_name = 'uk_quotations_store_number') > 0,
    'SELECT 1',
    'ALTER TABLE `quotations` ADD CONSTRAINT `uk_quotations_store_number` UNIQUE (store_id, quotation_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- orders
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'orders' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `orders` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `orders` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `orders` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'orders' AND constraint_name = 'fk_orders_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `orders` ADD CONSTRAINT `fk_orders_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'orders' AND index_name = 'idx_orders_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_orders_store_id` ON `orders` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `orders`.`order_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'orders'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'order_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `orders` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'orders' AND index_name = 'uk_orders_store_number') > 0,
    'SELECT 1',
    'ALTER TABLE `orders` ADD CONSTRAINT `uk_orders_store_number` UNIQUE (store_id, order_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- payments
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'payments' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `payments` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `payments` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `payments` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'payments' AND constraint_name = 'fk_payments_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `payments` ADD CONSTRAINT `fk_payments_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'idx_payments_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_payments_store_id` ON `payments` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `payments`.`payment_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'payments'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'payment_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `payments` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'uk_payments_store_number') > 0,
    'SELECT 1',
    'ALTER TABLE `payments` ADD CONSTRAINT `uk_payments_store_number` UNIQUE (store_id, payment_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- purchase_orders
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'purchase_orders' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `purchase_orders` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `purchase_orders` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `purchase_orders` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'purchase_orders' AND constraint_name = 'fk_purchase_orders_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `purchase_orders` ADD CONSTRAINT `fk_purchase_orders_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'purchase_orders' AND index_name = 'idx_purchase_orders_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_purchase_orders_store_id` ON `purchase_orders` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `purchase_orders`.`po_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'purchase_orders'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'po_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `purchase_orders` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'purchase_orders' AND index_name = 'uk_purchase_orders_store_number') > 0,
    'SELECT 1',
    'ALTER TABLE `purchase_orders` ADD CONSTRAINT `uk_purchase_orders_store_number` UNIQUE (store_id, po_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- distributor_payments
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'distributor_payments' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `distributor_payments` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `distributor_payments` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `distributor_payments` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'distributor_payments' AND constraint_name = 'fk_distributor_payments_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `distributor_payments` ADD CONSTRAINT `fk_distributor_payments_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'distributor_payments' AND index_name = 'idx_distributor_payments_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_distributor_payments_store_id` ON `distributor_payments` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

-- Drop only a legacy single-column unique index on `distributor_payments`.`payment_number`; keep tenant-scoped composites.
SET @v25_legacy_index = (
    SELECT index_name
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'distributor_payments'
      AND non_unique = 0
    GROUP BY index_name
    HAVING COUNT(*) = 1 AND MAX(column_name) = 'payment_number'
    LIMIT 1
);
SET @v25_sql = IF(
    @v25_legacy_index IS NULL,
    'SELECT 1',
    CONCAT('ALTER TABLE `distributor_payments` DROP INDEX `', REPLACE(@v25_legacy_index, '`', '``'), '`')
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'distributor_payments' AND index_name = 'uk_distributor_payments_store_number') > 0,
    'SELECT 1',
    'ALTER TABLE `distributor_payments` ADD CONSTRAINT `uk_distributor_payments_store_number` UNIQUE (store_id, payment_number)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- audit_logs
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'audit_logs' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `audit_logs` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `audit_logs` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `audit_logs` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'audit_logs' AND constraint_name = 'fk_audit_logs_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `audit_logs` ADD CONSTRAINT `fk_audit_logs_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'audit_logs' AND index_name = 'idx_audit_logs_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_audit_logs_store_id` ON `audit_logs` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- notification_dispatch_logs
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'notification_dispatch_logs' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `notification_dispatch_logs` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `notification_dispatch_logs` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `notification_dispatch_logs` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'notification_dispatch_logs' AND constraint_name = 'fk_notification_dispatch_logs_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `notification_dispatch_logs` ADD CONSTRAINT `fk_notification_dispatch_logs_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'notification_dispatch_logs' AND index_name = 'idx_notification_dispatch_logs_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_notification_dispatch_logs_store_id` ON `notification_dispatch_logs` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;


-- reminder_logs
SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'reminder_logs' AND column_name = 'store_id') > 0,
    'SELECT 1',
    'ALTER TABLE `reminder_logs` ADD COLUMN store_id BIGINT NULL'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

UPDATE `reminder_logs` SET store_id = 1 WHERE store_id IS NULL;

ALTER TABLE `reminder_logs` MODIFY COLUMN store_id BIGINT NOT NULL;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema = DATABASE() AND table_name = 'reminder_logs' AND constraint_name = 'fk_reminder_logs_store' AND constraint_type = 'FOREIGN KEY') > 0,
    'SELECT 1',
    'ALTER TABLE `reminder_logs` ADD CONSTRAINT `fk_reminder_logs_store` FOREIGN KEY (store_id) REFERENCES stores(id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;

SET @v25_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'reminder_logs' AND index_name = 'idx_reminder_logs_store_id') > 0,
    'SELECT 1',
    'CREATE INDEX `idx_reminder_logs_store_id` ON `reminder_logs` (store_id)'
);
PREPARE v25_stmt FROM @v25_sql;
EXECUTE v25_stmt;
DEALLOCATE PREPARE v25_stmt;
