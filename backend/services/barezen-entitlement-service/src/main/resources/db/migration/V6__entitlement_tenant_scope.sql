-- 权益按租户隔离：功能项与套餐绑定记录归属租户，功能编码在租户内唯一。
-- 存量数据归到平台保留租户。
ALTER TABLE features
    ADD COLUMN tenant_id uuid;

ALTER TABLE plan_features
    ADD COLUMN tenant_id uuid;

UPDATE features
SET tenant_id = '00000000-0000-0000-0000-0000000000f1'
WHERE tenant_id IS NULL;

UPDATE plan_features
SET tenant_id = '00000000-0000-0000-0000-0000000000f1'
WHERE tenant_id IS NULL;

ALTER TABLE features
    ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE plan_features
    ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE features
    DROP CONSTRAINT IF EXISTS uk_features_code;

CREATE UNIQUE INDEX uk_features_tenant_code
    ON features (tenant_id, code);

CREATE INDEX idx_features_tenant_code
    ON features (tenant_id, code);

CREATE INDEX idx_plan_features_tenant
    ON plan_features (tenant_id, plan_id);

ALTER TABLE customer_entitlements
    DROP CONSTRAINT IF EXISTS uk_customer_entitlements_period;

CREATE UNIQUE INDEX uk_customer_entitlements_tenant_period
    ON customer_entitlements (tenant_id, customer_id, feature_code, period_start);