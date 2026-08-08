-- 开发演示产品数据，生产环境不得加载本目录。
-- 产品 starter 挂在平台保留租户下，包含月付套餐 starter-monthly，价格为人民币 99.00 元。
INSERT INTO products (id, tenant_id, code, name, description, status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000301',
    '00000000-0000-0000-0000-0000000000f1',
    'starter',
    'Starter',
    '入门版产品',
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO plans (id, tenant_id, product_id, code, name, billing_interval, interval_count,
                   status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000302',
    '00000000-0000-0000-0000-0000000000f1',
    '00000000-0000-0000-0000-000000000301',
    'starter-monthly',
    'Starter Monthly',
    'MONTH',
    1,
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (id) DO NOTHING;

INSERT INTO prices (id, tenant_id, plan_id, currency, unit_amount, type, status, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000303',
    '00000000-0000-0000-0000-0000000000f1',
    '00000000-0000-0000-0000-000000000302',
    'CNY',
    9900,
    'RECURRING',
    'ACTIVE',
    now()
)
ON CONFLICT (id) DO NOTHING;
