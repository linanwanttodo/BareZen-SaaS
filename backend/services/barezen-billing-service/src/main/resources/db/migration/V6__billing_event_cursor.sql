-- 订阅事件顺序：账单只处理比已记录时间更新的 CREATED/RENEWED。
CREATE TABLE IF NOT EXISTS subscription_event_cursors (
    subscription_id uuid PRIMARY KEY,
    updated_at timestamptz NOT NULL
);
