-- V23: Persist async catalog preview and import jobs across restarts (H2 parity)

CREATE TABLE IF NOT EXISTS catalog_import_jobs (
    job_id VARCHAR(64) PRIMARY KEY,
    job_type VARCHAR(16) NOT NULL,
    brand_id BIGINT,
    brand_name VARCHAR(255),
    file_name VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    current_page INT NOT NULL DEFAULT 0,
    total_pages INT NOT NULL DEFAULT 0,
    progress_percent INT NOT NULL DEFAULT 0,
    stage_message VARCHAR(500),
    products_found INT NOT NULL DEFAULT 0,
    images_cropped INT NOT NULL DEFAULT 0,
    preview_result_json LONGTEXT,
    import_result_json LONGTEXT,
    error_message TEXT,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_catalog_jobs_status_updated ON catalog_import_jobs(status, updated_at);
CREATE INDEX IF NOT EXISTS idx_catalog_jobs_brand_created ON catalog_import_jobs(brand_id, created_at);
