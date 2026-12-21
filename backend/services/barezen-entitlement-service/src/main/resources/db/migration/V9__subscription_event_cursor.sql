-- 订阅事件顺序：记录每个订阅已处理事件的最新时间，迟到事件按旧版本丢弃。
CREATE TABLE IF NOT EXISTS subscription_event_cursors (
    subscription_id uuid PRIMARY KEY,
    updated_at timestamptz NOT NULL
);
