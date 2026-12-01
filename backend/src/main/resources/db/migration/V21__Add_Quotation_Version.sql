-- Migration V21: Add Optimistic Locking Version Column to Quotations

ALTER TABLE quotations ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
