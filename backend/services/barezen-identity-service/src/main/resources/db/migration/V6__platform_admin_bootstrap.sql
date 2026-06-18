-- 平台管理员自举：生产环境也要能创建 PLATFORM_ADMIN 角色与平台状态权限。
-- 该角色与权限只负责解锁网关 /platform-api/v1/system/services，账号必须仍由运维手工创建。
-- 固定 UUID 与开发种子保持一致；WHERE NOT EXISTS 保证重复执行不产生重复数据。

INSERT INTO roles (id, code, name)
SELECT '00000000-0000-0000-0000-000000000002', 'PLATFORM_ADMIN', '平台管理员'
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE code = 'PLATFORM_ADMIN');

INSERT INTO permissions (id, code, name, created_at)
SELECT '00000000-0000-0000-0000-000000000318', 'PLATFORM.SYSTEM.READ', '查看平台状态', now()
WHERE NOT EXISTS (SELECT 1 FROM permissions WHERE code = 'PLATFORM.SYSTEM.READ');

INSERT INTO role_permissions (id, role_id, permission_id)
SELECT '00000000-0000-0000-0000-000000000401', r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'PLATFORM.SYSTEM.READ'
WHERE r.code = 'PLATFORM_ADMIN'
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions rp
      WHERE rp.role_id = r.id AND rp.permission_id = p.id
  );