-- 订阅暂停状态：记录暂停时间，恢复时按暂停时长顺延周期。
ALTER TABLE subscriptions ADD COLUMN paused_at timestamptz;

CREATE INDEX idx_subscriptions_status_updated
    ON subscriptions (status, updated_at);
