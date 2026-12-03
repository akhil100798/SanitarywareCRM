-- V24: Track provider external message IDs (e.g. Meta wamid / Twilio SID) on notification dispatch logs

ALTER TABLE notification_dispatch_logs ADD COLUMN external_message_id VARCHAR(160);
CREATE INDEX idx_ndl_ext_msg ON notification_dispatch_logs (external_message_id);
