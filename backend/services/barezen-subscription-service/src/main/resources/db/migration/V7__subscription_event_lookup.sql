-- 结账会话回查订阅按事件类型与 detail 前缀匹配。
CREATE INDEX idx_subscription_events_type_detail
    ON subscription_events (type, detail);
