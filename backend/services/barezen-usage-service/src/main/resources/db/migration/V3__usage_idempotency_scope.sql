-- 幂等键改为按计量项唯一：同一业务事件在不同计量项下互不冲突，
-- 同一计量项内仍保证重复上报只落一条。
ALTER TABLE usage_events
    DROP CONSTRAINT IF EXISTS usage_events_idempotency_key_key;

CREATE UNIQUE INDEX uk_usage_events_meter_key
    ON usage_events (meter_id, idempotency_key);