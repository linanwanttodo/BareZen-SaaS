-- 发送失败自动重试：记录尝试次数与下次重试时间。
ALTER TABLE notification_messages ADD COLUMN IF NOT EXISTS attempts integer NOT NULL DEFAULT 0;
ALTER TABLE notification_messages ADD COLUMN IF NOT EXISTS next_retry_at timestamptz;
