-- Entitlement 服务基础表：功能项、套餐功能与客户权益。
-- 租户、客户与套餐分布在其他服务的数据库中，这里只按 ID 引用，不建立跨库外键。
-- 功能编码全局唯一；套餐内功能编码唯一；同一客户、功能与周期起点唯一。
CREATE TABLE features (
    id uuid PRIMARY KEY,
    code varchar(50) NOT NULL,
    name varchar(100) NOT NULL,
    type varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uk_features_code UNIQUE (code)
);

CREATE TABLE plan_features (
    id uuid PRIMARY KEY,
    plan_id uuid NOT NULL,
    feature_code varchar(50) NOT NULL,
    limit_value bigint,
    created_at timestamptz NOT NULL,
    CONSTRAINT uk_plan_features_plan_feature UNIQUE (plan_id, feature_code)
);

CREATE TABLE customer_entitlements (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    feature_code varchar(50) NOT NULL,
    limit_value bigint,
    used_value bigint NOT NULL DEFAULT 0,
    period_start timestamptz NOT NULL,
    period_end timestamptz NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uk_customer_entitlements_period
        UNIQUE (customer_id, feature_code, period_start)
);

CREATE INDEX idx_customer_entitlements_customer
    ON customer_entitlements (customer_id);

CREATE INDEX idx_plan_features_feature
    ON plan_features (feature_code);