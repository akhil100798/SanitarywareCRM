-- Migration V21: Add Optimistic Locking Version Column to Quotations (H2 Dialect)

ALTER TABLE quotations ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
