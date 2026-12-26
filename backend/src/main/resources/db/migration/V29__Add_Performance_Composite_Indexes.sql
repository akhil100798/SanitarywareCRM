-- V29: Add composite indexes for hot multi-tenant list and report queries (MySQL / TiDB Cloud)

SET @v29_idx_orders_store_date = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'orders' AND index_name = 'idx_orders_store_date_desc') > 0,
    'SELECT 1',
    'CREATE INDEX idx_orders_store_date_desc ON orders(store_id, order_date DESC)'
);
PREPARE v29_stmt FROM @v29_idx_orders_store_date;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_orders_store_status = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'orders' AND index_name = 'idx_orders_store_status') > 0,
    'SELECT 1',
    'CREATE INDEX idx_orders_store_status ON orders(store_id, status)'
);
PREPARE v29_stmt FROM @v29_idx_orders_store_status;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_orders_store_customer = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'orders' AND index_name = 'idx_orders_store_customer') > 0,
    'SELECT 1',
    'CREATE INDEX idx_orders_store_customer ON orders(store_id, customer_id)'
);
PREPARE v29_stmt FROM @v29_idx_orders_store_customer;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_payments_store_date = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'idx_payments_store_date_desc') > 0,
    'SELECT 1',
    'CREATE INDEX idx_payments_store_date_desc ON payments(store_id, payment_date DESC)'
);
PREPARE v29_stmt FROM @v29_idx_payments_store_date;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_payments_store_order = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'idx_payments_store_order') > 0,
    'SELECT 1',
    'CREATE INDEX idx_payments_store_order ON payments(store_id, order_id)'
);
PREPARE v29_stmt FROM @v29_idx_payments_store_order;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_po_store_date = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'purchase_orders' AND index_name = 'idx_po_store_date_desc') > 0,
    'SELECT 1',
    'CREATE INDEX idx_po_store_date_desc ON purchase_orders(store_id, order_date DESC)'
);
PREPARE v29_stmt FROM @v29_idx_po_store_date;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_po_store_dist = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'purchase_orders' AND index_name = 'idx_po_store_distributor') > 0,
    'SELECT 1',
    'CREATE INDEX idx_po_store_distributor ON purchase_orders(store_id, distributor_id)'
);
PREPARE v29_stmt FROM @v29_idx_po_store_dist;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_qtn_store_date = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'quotations' AND index_name = 'idx_quotations_store_date_desc') > 0,
    'SELECT 1',
    'CREATE INDEX idx_quotations_store_date_desc ON quotations(store_id, quotation_date DESC)'
);
PREPARE v29_stmt FROM @v29_idx_qtn_store_date;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_qtn_store_status = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'quotations' AND index_name = 'idx_quotations_store_status') > 0,
    'SELECT 1',
    'CREATE INDEX idx_quotations_store_status ON quotations(store_id, status)'
);
PREPARE v29_stmt FROM @v29_idx_qtn_store_status;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_prod_store_active = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'products' AND index_name = 'idx_products_store_active_avail_name') > 0,
    'SELECT 1',
    'CREATE INDEX idx_products_store_active_avail_name ON products(store_id, is_active, is_available, name)'
);
PREPARE v29_stmt FROM @v29_idx_prod_store_active;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;

SET @v29_idx_audit_store_created = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
      WHERE table_schema = DATABASE() AND table_name = 'audit_logs' AND index_name = 'idx_audit_logs_store_created_desc') > 0,
    'SELECT 1',
    'CREATE INDEX idx_audit_logs_store_created_desc ON audit_logs(store_id, created_at DESC)'
);
PREPARE v29_stmt FROM @v29_idx_audit_store_created;
EXECUTE v29_stmt;
DEALLOCATE PREPARE v29_stmt;
