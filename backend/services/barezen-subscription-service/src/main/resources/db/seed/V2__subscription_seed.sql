-- 开发演示客户数据，生产环境不得加载本目录。
-- 租户 00000000-0000-0000-0000-000000000201 来自 Tenant 服务的开发种子，这里只按值引用。
INSERT INTO customers (id, tenant_id, email, name, external_ref, status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000211',
    '00000000-0000-0000-0000-000000000201',
    'demo-customer@barezen.local',
    'Demo Customer',
    NULL,
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (tenant_id, email) DO NOTHING;
