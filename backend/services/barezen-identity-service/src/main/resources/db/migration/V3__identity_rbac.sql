-- 权限点、角色权限与登录记录。
-- 权限点编码全大写点分；角色权限多对多；登录记录只用于审计与锁定判定。

CREATE TABLE permissions (
    id uuid PRIMARY KEY,
    code varchar(100) NOT NULL UNIQUE,
    name varchar(100) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE role_permissions (
    id uuid PRIMARY KEY,
    role_id uuid NOT NULL REFERENCES roles (id),
    permission_id uuid NOT NULL REFERENCES permissions (id),
    UNIQUE (role_id, permission_id)
);

CREATE TABLE login_records (
    id uuid PRIMARY KEY,
    user_id uuid REFERENCES users (id),
    email varchar(320) NOT NULL,
    success boolean NOT NULL,
    failure_reason varchar(50),
    ip_address varchar(64),
    user_agent varchar(300),
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_login_records_email_created
    ON login_records (email, created_at DESC);

CREATE INDEX idx_login_records_user_created
    ON login_records (user_id, created_at DESC);
