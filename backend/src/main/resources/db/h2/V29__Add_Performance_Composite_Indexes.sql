-- V29: Add composite indexes for hot multi-tenant list and report queries (H2 dialect parity)

CREATE INDEX IF NOT EXISTS idx_orders_store_date_desc ON orders(store_id, order_date DESC);
CREATE INDEX IF NOT EXISTS idx_orders_store_status ON orders(store_id, status);
CREATE INDEX IF NOT EXISTS idx_orders_store_customer ON orders(store_id, customer_id);

CREATE INDEX IF NOT EXISTS idx_payments_store_date_desc ON payments(store_id, payment_date DESC);
CREATE INDEX IF NOT EXISTS idx_payments_store_order ON payments(store_id, order_id);

CREATE INDEX IF NOT EXISTS idx_po_store_date_desc ON purchase_orders(store_id, order_date DESC);
CREATE INDEX IF NOT EXISTS idx_po_store_distributor ON purchase_orders(store_id, distributor_id);

CREATE INDEX IF NOT EXISTS idx_quotations_store_date_desc ON quotations(store_id, quotation_date DESC);
CREATE INDEX IF NOT EXISTS idx_quotations_store_status ON quotations(store_id, status);

CREATE INDEX IF NOT EXISTS idx_products_store_active_avail_name ON products(store_id, is_active, is_available, name);

CREATE INDEX IF NOT EXISTS idx_audit_logs_store_created_desc ON audit_logs(store_id, created_at DESC);
