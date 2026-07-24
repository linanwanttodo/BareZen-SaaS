-- 多实例投递认领：同一事件只允许一个调度器实例发布。
ALTER TABLE subscription_outbox_events
    ADD COLUMN claimed_at timestamptz;
