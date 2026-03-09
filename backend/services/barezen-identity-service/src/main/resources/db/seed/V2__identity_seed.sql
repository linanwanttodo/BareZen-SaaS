-- 开发演示种子数据。
-- 该账号只用于本地 dev 联调，生产环境不得加载本目录。
-- 邮箱 admin@barezen.local，密码见开发文档，数据库中只保存 BCrypt 哈希。
INSERT INTO roles (id, code, name)
VALUES ('00000000-0000-0000-0000-000000000001', 'ADMIN', '管理员')
ON CONFLICT (code) DO NOTHING;

INSERT INTO users (id, email, password_hash, display_name, status, created_at, updated_at)
VALUES (
    '00000000-0000-0000-0000-000000000101',
    'admin@barezen.local',
    '$2b$10$Y.l0yuMhGvkxxm1r5brcxuGPqoT.Cp/G6ovD1NJk1xHW3zDhUl6om',
    '开发管理员',
    'ACTIVE',
    now(),
    now()
)
ON CONFLICT (email) DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM users u, roles r
WHERE u.email = 'admin@barezen.local' AND r.code = 'ADMIN'
ON CONFLICT DO NOTHING;