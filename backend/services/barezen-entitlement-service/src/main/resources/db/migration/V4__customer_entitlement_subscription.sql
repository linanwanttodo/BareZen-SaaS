-- 权益按订阅维度隔离：同一客户可同时持有多订阅，撤销与配额恢复只影响所属订阅。
ALTER TABLE customer_entitlements ADD COLUMN subscription_id uuid;

ALTER TABLE customer_entitlements
    DROP CONSTRAINT IF EXISTS uk_customer_entitlements_period;

CREATE INDEX idx_customer_entitlements_subscription
    ON customer_entitlements (subscription_id, status);

-- 订阅授予：同一订阅、功能、周期起点唯一。
CREATE UNIQUE INDEX uk_customer_entitlements_sub_period
    ON customer_entitlements (subscription_id, feature_code, period_start)
    WHERE subscription_id IS NOT NULL;

-- 手工授予：没有订阅归属时保持按客户、功能、周期起点唯一。
CREATE UNIQUE INDEX uk_customer_entitlements_manual_period
    ON customer_entitlements (customer_id, feature_code, period_start)
    WHERE subscription_id IS NULL;
