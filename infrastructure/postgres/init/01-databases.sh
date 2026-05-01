#!/bin/bash
set -euo pipefail

# BareZen-SaaS 数据库初始化
# 为 10 个业务服务创建独立逻辑库和独立用户
# 脚本只在数据卷首次初始化时执行一次：库不存在的判断由入口脚本保证
# 角色创建使用 IF NOT EXISTS，重复执行不会报错
# 不创建 service_metadata 表
# 数据库口令由环境变量 BAREZEN_DB_PASSWORD 提供，不写入仓库

: "${BAREZEN_DB_PASSWORD:?BAREZEN_DB_PASSWORD 未设置}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<SQL
-- BareZen-SaaS 数据库初始化
-- 为 10 个业务服务创建独立逻辑库和独立用户
-- 脚本只在数据卷首次初始化时执行一次：库不存在的判断由入口脚本保证
-- 角色创建使用 IF NOT EXISTS，重复执行不会报错
-- 不创建 service_metadata 表

-- identity 服务
CREATE DATABASE identity_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'identity_user') THEN
        CREATE ROLE identity_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE identity_db TO identity_user;
ALTER DATABASE identity_db OWNER TO identity_user;

-- tenant 服务
CREATE DATABASE tenant_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'tenant_user') THEN
        CREATE ROLE tenant_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE tenant_db TO tenant_user;
ALTER DATABASE tenant_db OWNER TO tenant_user;

-- catalog 服务
CREATE DATABASE catalog_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'catalog_user') THEN
        CREATE ROLE catalog_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE catalog_db TO catalog_user;
ALTER DATABASE catalog_db OWNER TO catalog_user;

-- subscription 服务
CREATE DATABASE subscription_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'subscription_user') THEN
        CREATE ROLE subscription_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE subscription_db TO subscription_user;
ALTER DATABASE subscription_db OWNER TO subscription_user;

-- payment 服务
CREATE DATABASE payment_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'payment_user') THEN
        CREATE ROLE payment_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE payment_db TO payment_user;
ALTER DATABASE payment_db OWNER TO payment_user;

-- billing 服务
CREATE DATABASE billing_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'billing_user') THEN
        CREATE ROLE billing_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE billing_db TO billing_user;
ALTER DATABASE billing_db OWNER TO billing_user;

-- usage 服务
CREATE DATABASE usage_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'usage_user') THEN
        CREATE ROLE usage_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE usage_db TO usage_user;
ALTER DATABASE usage_db OWNER TO usage_user;

-- entitlement 服务
CREATE DATABASE entitlement_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'entitlement_user') THEN
        CREATE ROLE entitlement_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE entitlement_db TO entitlement_user;
ALTER DATABASE entitlement_db OWNER TO entitlement_user;

-- webhook 服务
CREATE DATABASE webhook_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'webhook_user') THEN
        CREATE ROLE webhook_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE webhook_db TO webhook_user;
ALTER DATABASE webhook_db OWNER TO webhook_user;

-- notification 服务
CREATE DATABASE notification_db;
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'notification_user') THEN
        CREATE ROLE notification_user LOGIN PASSWORD '$BAREZEN_DB_PASSWORD';
    END IF;
END
$$;
GRANT ALL PRIVILEGES ON DATABASE notification_db TO notification_user;
ALTER DATABASE notification_db OWNER TO notification_user;

SQL
