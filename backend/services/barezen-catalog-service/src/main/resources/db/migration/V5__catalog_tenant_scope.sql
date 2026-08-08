-- 目录按租户隔离：产品、套餐与价格都记录归属租户。
-- 存量数据归到平台保留租户；产品 code 由全局唯一改为租户内唯一。
ALTER TABLE products
    ADD COLUMN tenant_id uuid;

ALTER TABLE plans
    ADD COLUMN tenant_id uuid;

ALTER TABLE prices
    ADD COLUMN tenant_id uuid;

UPDATE products
SET tenant_id = '00000000-0000-0000-0000-0000000000f1'
WHERE tenant_id IS NULL;

UPDATE plans
SET tenant_id = '00000000-0000-0000-0000-0000000000f1'
WHERE tenant_id IS NULL;

UPDATE prices
SET tenant_id = '00000000-0000-0000-0000-0000000000f1'
WHERE tenant_id IS NULL;

ALTER TABLE products
    ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE plans
    ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE prices
    ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE products
    DROP CONSTRAINT IF EXISTS products_code_key;

CREATE UNIQUE INDEX uk_products_tenant_code
    ON products (tenant_id, code);

CREATE INDEX idx_products_tenant_created
    ON products (tenant_id, created_at);

CREATE INDEX idx_plans_tenant_created
    ON plans (tenant_id, created_at);

CREATE INDEX idx_prices_tenant_created
    ON prices (tenant_id, created_at);