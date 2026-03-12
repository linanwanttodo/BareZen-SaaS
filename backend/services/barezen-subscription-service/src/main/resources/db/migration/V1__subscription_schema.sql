-- Subscription 服务基础表：客户、结账会话、订阅与订阅事件。
-- 租户、套餐与价格分布在其他服务的数据库中，这里只按 ID 引用，不建立跨库外键。
CREATE TABLE customers (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    email varchar(320) NOT NULL,
    name varchar(100) NOT NULL,
    external_ref varchar(100),
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    UNIQUE (tenant_id, email)
);

CREATE TABLE checkout_sessions (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL REFERENCES customers (id),
    plan_id uuid NOT NULL,
    price_id uuid NOT NULL,
    status varchar(20) NOT NULL,
    success_url varchar(500),
    cancel_url varchar(500),
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    completed_at timestamptz,
    payment_reference varchar(100)
);

CREATE TABLE subscriptions (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL REFERENCES customers (id),
    plan_id uuid NOT NULL,
    price_id uuid NOT NULL,
    status varchar(20) NOT NULL,
    current_period_start timestamptz NOT NULL,
    current_period_end timestamptz NOT NULL,
    cancel_at_period_end boolean NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    canceled_at timestamptz
);

CREATE TABLE subscription_events (
    id uuid PRIMARY KEY,
    subscription_id uuid NOT NULL REFERENCES subscriptions (id),
    type varchar(50) NOT NULL,
    detail varchar(500),
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_subscriptions_customer_id ON subscriptions (customer_id);
CREATE INDEX idx_subscriptions_tenant_status ON subscriptions (tenant_id, status);
CREATE INDEX idx_checkout_sessions_status_expires ON checkout_sessions (status, expires_at);
