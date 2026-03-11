-- 开发演示产品数据，生产环境不得加载本目录。
-- 产品 starter 包含月付套餐 starter-monthly，价格为人民币 99.00 元。
INSERT INTO products (id, code, name, description, status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000301',
    'starter',
    'Starter',
    '入门版产品',
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (code) DO NOTHING;

INSERT INTO plans (id, product_id, code, name, billing_interval, interval_count,
                   status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000302',
    '00000000-0000-0000-0000-000000000301',
    'starter-monthly',
    'Starter Monthly',
    'MONTH',
    1,
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (product_id, code) DO NOTHING;

INSERT INTO prices (id, plan_id, currency, unit_amount, type, status, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000303',
    '00000000-0000-0000-0000-000000000302',
    'CNY',
    9900,
    'RECURRING',
    'ACTIVE',
    now()
)
ON CONFLICT (plan_id, currency, type) DO NOTHING;
