-- 退款自动重试元数据：次数与下次重试时间。
ALTER TABLE refunds
    ADD COLUMN retry_count int NOT NULL DEFAULT 0,
    ADD COLUMN next_retry_at timestamptz;

CREATE INDEX idx_refunds_retry_due
    ON refunds (next_retry_at)
    WHERE status = 'FAILED';
