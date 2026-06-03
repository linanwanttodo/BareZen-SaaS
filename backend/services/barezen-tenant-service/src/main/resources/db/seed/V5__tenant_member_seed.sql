-- 开发演示：管理员用户加入演示租户，供开发者门户按用户查询租户。
INSERT INTO tenant_members (id, tenant_id, user_id, role, status, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000701',
    '00000000-0000-0000-0000-000000000201',
    '00000000-0000-0000-0000-000000000101',
    'OWNER',
    'ACTIVE',
    now()
)
ON CONFLICT DO NOTHING;
