-- Tenant 服务基础表：租户、租户成员与开发者应用。
CREATE TABLE tenants (
    id uuid PRIMARY KEY,
    name varchar(100) NOT NULL,
    slug varchar(40) NOT NULL UNIQUE,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE tenant_members (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants (id),
    user_id uuid NOT NULL,
    role varchar(20) NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (tenant_id, user_id)
);

CREATE TABLE applications (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL REFERENCES tenants (id),
    name varchar(100) NOT NULL,
    client_id varchar(64) NOT NULL UNIQUE,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    UNIQUE (tenant_id, name)
);