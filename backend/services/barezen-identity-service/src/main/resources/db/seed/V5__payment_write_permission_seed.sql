-- 开发种子：支付意图维护权限（关联订阅等内部编排使用）。
INSERT INTO permissions (id, code, name, created_at)
VALUES ('00000000-0000-0000-0000-000000000321', 'PAYMENT.WRITE', '维护支付意图', now())
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (id, role_id, permission_id)
SELECT gen_random_uuid(), r.id, p.id
FROM roles r, permissions p
WHERE r.code = 'ADMIN' AND p.code = 'PAYMENT.WRITE'
ON CONFLICT DO NOTHING;
