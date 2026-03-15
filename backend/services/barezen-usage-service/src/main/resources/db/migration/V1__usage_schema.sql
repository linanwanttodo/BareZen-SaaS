-- Usage 服务基础表：计量项与用量事件。
-- 租户与客户分布在其他服务的数据库中，这里只按 ID 引用，不建立跨库外键。
-- 同一租户下计量项编码唯一；幂等键全局唯一，用于重复上报去重。
CREATE TABLE meters (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    code varchar(50) NOT NULL,
    name varchar(100) NOT NULL,
    unit varchar(30) NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uk_meters_tenant_code UNIQUE (tenant_id, code)
);

CREATE TABLE usage_events (
    id uuid PRIMARY KEY,
    meter_id uuid NOT NULL REFERENCES meters (id),
    customer_id uuid NOT NULL,
    quantity bigint NOT NULL,
    occurred_at timestamptz NOT NULL,
    idempotency_key varchar(100) NOT NULL UNIQUE,
    properties text,
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_usage_events_lookup
    ON usage_events (meter_id, customer_id, occurred_at);