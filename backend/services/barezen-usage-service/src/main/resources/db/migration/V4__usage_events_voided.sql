-- 用量事件软作废：保留原始记录，计费聚合排除已作废事件。
-- 作废后同一幂等键不可再次上报，服务层返回冲突。
ALTER TABLE usage_events ADD COLUMN voided_at timestamptz;
ALTER TABLE usage_events ADD COLUMN void_reason varchar(200);

-- 有效事件的部分索引：聚合只扫描未作废行，历史索引仍服务带作废行的列表查询。
CREATE INDEX idx_usage_events_active
    ON usage_events (meter_id, customer_id, occurred_at)
    WHERE voided_at IS NULL;
