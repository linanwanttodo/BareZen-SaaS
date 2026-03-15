-- 开发演示计量项，生产环境不得加载本目录。
-- 租户 ID 与 Tenant 服务的开发演示租户保持一致，这里只按值引用，不共享表。
INSERT INTO meters (id, tenant_id, code, name, unit, status, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000203',
    '00000000-0000-0000-0000-000000000201',
    'demo-requests',
    '请求数',
    'requests',
    'ACTIVE',
    now()
)
ON CONFLICT (tenant_id, code) DO NOTHING;