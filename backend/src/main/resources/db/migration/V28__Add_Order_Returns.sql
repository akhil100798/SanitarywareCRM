-- V28: Add customer order returns & billing adjustment tracking

SET @v28_col_ret_total = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'orders' AND column_name = 'returned_total') > 0,
    'SELECT 1',
    'ALTER TABLE orders ADD COLUMN returned_total DECIMAL(10, 2) NOT NULL DEFAULT 0.00'
);
PREPARE v28_stmt_ret_total FROM @v28_col_ret_total;
EXECUTE v28_stmt_ret_total;
DEALLOCATE PREPARE v28_stmt_ret_total;

SET @v28_col_refunded = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'orders' AND column_name = 'refunded_amount') > 0,
    'SELECT 1',
    'ALTER TABLE orders ADD COLUMN refunded_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00'
);
PREPARE v28_stmt_refunded FROM @v28_col_refunded;
EXECUTE v28_stmt_refunded;
DEALLOCATE PREPARE v28_stmt_refunded;

SET @v28_col_ret_qty = IF(
    (SELECT COUNT(*) FROM information_schema.columns
      WHERE table_schema = DATABASE() AND table_name = 'order_items' AND column_name = 'returned_quantity') > 0,
    'SELECT 1',
    'ALTER TABLE order_items ADD COLUMN returned_quantity INT NOT NULL DEFAULT 0'
);
PREPARE v28_stmt_ret_qty FROM @v28_col_ret_qty;
EXECUTE v28_stmt_ret_qty;
DEALLOCATE PREPARE v28_stmt_ret_qty;

CREATE TABLE IF NOT EXISTS order_returns (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    store_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    return_number VARCHAR(50) NOT NULL,
    return_date DATE NOT NULL,
    reason VARCHAR(500) NULL,
    returned_subtotal DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    returned_tax_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    returned_discount_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    returned_total DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    refund_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    refund_method VARCHAR(30) NULL,
    restocked BOOLEAN NOT NULL DEFAULT TRUE,
    notes TEXT NULL,
    created_by BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_order_returns_store_number UNIQUE (store_id, return_number),
    CONSTRAINT fk_order_returns_store FOREIGN KEY (store_id) REFERENCES stores(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_returns_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT fk_order_returns_user FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE SET NULL
);

SET @v28_idx_ret_order = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'order_returns' AND index_name = 'idx_order_returns_order') > 0,
    'SELECT 1',
    'CREATE INDEX idx_order_returns_order ON order_returns(store_id, order_id)'
);
PREPARE v28_stmt_idx_ret_order FROM @v28_idx_ret_order;
EXECUTE v28_stmt_idx_ret_order;
DEALLOCATE PREPARE v28_stmt_idx_ret_order;

CREATE TABLE IF NOT EXISTS order_return_items (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    order_return_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL,
    discount_percentage DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    line_total DECIMAL(10, 2) NOT NULL,
    CONSTRAINT fk_ori_return FOREIGN KEY (order_return_id) REFERENCES order_returns(id) ON DELETE CASCADE,
    CONSTRAINT fk_ori_order_item FOREIGN KEY (order_item_id) REFERENCES order_items(id) ON DELETE CASCADE,
    CONSTRAINT fk_ori_product FOREIGN KEY (product_id) REFERENCES products(id)
);

SET @v28_idx_ori_ret = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'order_return_items' AND index_name = 'idx_order_return_items_ret') > 0,
    'SELECT 1',
    'CREATE INDEX idx_order_return_items_ret ON order_return_items(order_return_id)'
);
PREPARE v28_stmt_idx_ori_ret FROM @v28_idx_ori_ret;
EXECUTE v28_stmt_idx_ori_ret;
DEALLOCATE PREPARE v28_stmt_idx_ori_ret;
