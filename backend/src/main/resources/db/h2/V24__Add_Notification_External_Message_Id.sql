-- V24: Track provider external message IDs on notification dispatch logs (H2 parity)

ALTER TABLE notification_dispatch_logs ADD COLUMN external_message_id VARCHAR(160);
CREATE INDEX IF NOT EXISTS idx_ndl_ext_msg ON notification_dispatch_logs (external_message_id);
