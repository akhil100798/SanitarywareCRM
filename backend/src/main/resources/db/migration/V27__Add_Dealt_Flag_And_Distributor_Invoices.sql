-- V27: Track actively dealt store products, purchase discount percentage, and distributor invoice PDF imports

SET @v27_col_dealt = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'products' AND column_name = 'is_dealt') > 0,
    'SELECT 1',
    'ALTER TABLE products ADD COLUMN is_dealt BOOLEAN NOT NULL DEFAULT TRUE'
);
PREPARE v27_stmt_dealt FROM @v27_col_dealt;
EXECUTE v27_stmt_dealt;
DEALLOCATE PREPARE v27_stmt_dealt;

SET @v27_col_pdisc = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'products' AND column_name = 'purchase_discount_percentage') > 0,
    'SELECT 1',
    'ALTER TABLE products ADD COLUMN purchase_discount_percentage DECIMAL(5,2) NULL'
);
PREPARE v27_stmt_pdisc FROM @v27_col_pdisc;
EXECUTE v27_stmt_pdisc;
DEALLOCATE PREPARE v27_stmt_pdisc;

UPDATE products
SET is_dealt = FALSE
WHERE stock_quantity = 0
  AND purchase_price IS NULL
  AND specifications LIKE 'Source PDF page:%';

SET @v27_idx_dealt = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'products' AND index_name = 'idx_products_store_dealt') > 0,
    'SELECT 1',
    'CREATE INDEX idx_products_store_dealt ON products(store_id, is_dealt)'
);
PREPARE v27_stmt_idx_dealt FROM @v27_idx_dealt;
EXECUTE v27_stmt_idx_dealt;
DEALLOCATE PREPARE v27_stmt_idx_dealt;

CREATE TABLE IF NOT EXISTS distributor_invoices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    store_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    distributor_id BIGINT NULL,
    supplier_name VARCHAR(200) NULL,
    invoice_number VARCHAR(100) NULL,
    invoice_date DATE NULL,
    file_name VARCHAR(255) NOT NULL,
    file_sha256 VARCHAR(64) NOT NULL,
    total_items INT NOT NULL DEFAULT 0,
    total_quantity INT NOT NULL DEFAULT 0,
    gross_amount DECIMAL(12,2) NULL,
    store_discount_percentage DECIMAL(5,2) NULL,
    store_discount_amount DECIMAL(12,2) NULL,
    net_amount DECIMAL(12,2) NULL,
    notes TEXT NULL,
    created_by BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_dist_invoices_store FOREIGN KEY (store_id) REFERENCES stores(id) ON DELETE CASCADE,
    CONSTRAINT fk_dist_invoices_brand FOREIGN KEY (brand_id) REFERENCES brands(id) ON DELETE RESTRICT,
    CONSTRAINT fk_dist_invoices_distributor FOREIGN KEY (distributor_id) REFERENCES distributors(id) ON DELETE SET NULL
);

SET @v27_idx_di_store = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'distributor_invoices' AND index_name = 'idx_dist_invoices_store_brand') > 0,
    'SELECT 1',
    'CREATE INDEX idx_dist_invoices_store_brand ON distributor_invoices(store_id, brand_id)'
);
PREPARE v27_stmt_idx_di FROM @v27_idx_di_store;
EXECUTE v27_stmt_idx_di;
DEALLOCATE PREPARE v27_stmt_idx_di;

CREATE TABLE IF NOT EXISTS distributor_invoice_items (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    distributor_invoice_id BIGINT NOT NULL,
    product_id BIGINT NULL,
    sku VARCHAR(100) NULL,
    hsn_code VARCHAR(20) NULL,
    product_name VARCHAR(255) NOT NULL,
    quantity INT NOT NULL,
    unit_rate DECIMAL(12,2) NULL,
    store_discount_percentage DECIMAL(5,2) NULL,
    secondary_discount_percentage DECIMAL(5,2) NULL,
    net_unit_cost DECIMAL(12,2) NULL,
    gst_rate DECIMAL(5,2) NULL,
    line_total DECIMAL(12,2) NULL,
    matched BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_dist_invoice_items_invoice FOREIGN KEY (distributor_invoice_id) REFERENCES distributor_invoices(id) ON DELETE CASCADE,
    CONSTRAINT fk_dist_invoice_items_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE SET NULL
);

SET @v27_idx_dii_inv = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'distributor_invoice_items' AND index_name = 'idx_dist_invoice_items_invoice') > 0,
    'SELECT 1',
    'CREATE INDEX idx_dist_invoice_items_invoice ON distributor_invoice_items(distributor_invoice_id)'
);
PREPARE v27_stmt_idx_dii FROM @v27_idx_dii_inv;
EXECUTE v27_stmt_idx_dii;
DEALLOCATE PREPARE v27_stmt_idx_dii;
