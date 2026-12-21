-- 生产 RBAC 自举：全新生产库同样需要 ADMIN 角色与全部业务权限点。
-- 逐条 INSERT + WHERE NOT EXISTS，兼容 PostgreSQL 与测试库（H2）。
-- 不创建任何用户账号。

INSERT INTO roles (id, code, name)
SELECT '00000000-0000-0000-0000-000000000001', 'ADMIN', '管理员'
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE code = 'ADMIN');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000301', 'TENANT.READ', '查看租户', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'TENANT.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000302', 'TENANT.WRITE', '维护租户', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'TENANT.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000303', 'CATALOG.READ', '查看目录', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'CATALOG.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000304', 'CATALOG.WRITE', '维护目录', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'CATALOG.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000305', 'SUBSCRIPTION.READ', '查看订阅', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'SUBSCRIPTION.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000306', 'SUBSCRIPTION.WRITE', '维护订阅', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'SUBSCRIPTION.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000307', 'PAYMENT.READ', '查看支付', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'PAYMENT.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000308', 'PAYMENT.REFUND', '发起退款', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'PAYMENT.REFUND');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000309', 'BILLING.READ', '查看账单', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'BILLING.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000310', 'BILLING.WRITE', '维护账单', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'BILLING.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000311', 'USAGE.READ', '查看用量', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'USAGE.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000312', 'ENTITLEMENT.READ', '查看权益', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'ENTITLEMENT.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000313', 'ENTITLEMENT.WRITE', '维护权益', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'ENTITLEMENT.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000314', 'WEBHOOK.READ', '查看 Webhook', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'WEBHOOK.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000315', 'WEBHOOK.WRITE', '维护 Webhook', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'WEBHOOK.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000316', 'NOTIFICATION.READ', '查看通知', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'NOTIFICATION.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000317', 'NOTIFICATION.WRITE', '维护通知', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'NOTIFICATION.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000318', 'PLATFORM.SYSTEM.READ', '查看平台状态', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'PLATFORM.SYSTEM.READ');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000319', 'IDENTITY.USER.WRITE', '维护用户与角色', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'IDENTITY.USER.WRITE');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000320', 'IDENTITY.RBAC.WRITE', '维护权限点与角色权限', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'IDENTITY.RBAC.WRITE');

INSERT INTO role_permissions (id, role_id, permission_id)
SELECT gen_random_uuid(), r.id, p.id
FROM roles r, permissions p
WHERE r.code = 'ADMIN'
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions rp
      WHERE rp.role_id = r.id AND rp.permission_id = p.id
  );
