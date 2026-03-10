-- 开发演示租户数据，生产环境不得加载本目录。
-- 成员 user_id 与 Identity 服务的开发管理员保持一致，这里只按值引用，不共享表。
INSERT INTO tenants (id, name, slug, status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000201',
    'Demo Tenant',
    'demo',
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (slug) DO NOTHING;

INSERT INTO tenant_members (id, tenant_id, user_id, role, status, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000202',
    '00000000-0000-0000-0000-000000000201',
    '00000000-0000-0000-0000-000000000101',
    'OWNER',
    'ACTIVE',
    now()
)
ON CONFLICT (tenant_id, user_id) DO NOTHING;