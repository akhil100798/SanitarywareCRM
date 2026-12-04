CREATE TABLE store_discount_rules (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    store_id BIGINT NOT NULL,
    brand_id BIGINT NULL,
    category_id BIGINT NULL,
    customer_type VARCHAR(20) NULL,
    discount_percent DECIMAL(5,2) NOT NULL,
    max_discount_percent DECIMAL(5,2) NOT NULL,
    effective_from DATE NULL,
    effective_to DATE NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    notes TEXT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_store_discount_rules_store FOREIGN KEY (store_id) REFERENCES stores(id) ON DELETE CASCADE,
    CONSTRAINT fk_store_discount_rules_brand FOREIGN KEY (brand_id) REFERENCES brands(id) ON DELETE SET NULL,
    CONSTRAINT fk_store_discount_rules_category FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE SET NULL,
    CONSTRAINT chk_store_discount_rules_percentages CHECK (
        discount_percent >= 0
        AND discount_percent <= max_discount_percent
        AND max_discount_percent <= 100
    ),
    CONSTRAINT chk_store_discount_rules_date_range CHECK (
        effective_from IS NULL OR effective_to IS NULL OR effective_to >= effective_from
    )
);

CREATE INDEX idx_store_discount_rules_store_active ON store_discount_rules(store_id, is_active);
CREATE INDEX idx_store_discount_rules_store_brand ON store_discount_rules(store_id, brand_id);
CREATE INDEX idx_store_discount_rules_store_category ON store_discount_rules(store_id, category_id);
CREATE INDEX idx_store_discount_rules_store_customer_type ON store_discount_rules(store_id, customer_type);
