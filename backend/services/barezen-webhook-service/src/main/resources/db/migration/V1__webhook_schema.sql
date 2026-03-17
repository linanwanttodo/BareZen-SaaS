-- Webhook 服务基础表：投递端点与投递记录。
-- 租户只按 ID 引用，不建立跨库外键。
-- 同一端点下同一事件只投递一次，由唯一约束保证。
CREATE TABLE webhook_endpoints (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    url varchar(500) NOT NULL,
    secret varchar(100) NOT NULL,
    events varchar(500) NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE webhook_deliveries (
    id uuid PRIMARY KEY,
    endpoint_id uuid NOT NULL REFERENCES webhook_endpoints (id),
    event_id varchar(100) NOT NULL,
    event_type varchar(100) NOT NULL,
    payload text NOT NULL,
    status varchar(20) NOT NULL,
    attempts int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz,
    last_error varchar(300),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uk_webhook_deliveries_endpoint_event UNIQUE (endpoint_id, event_id)
);

CREATE INDEX idx_webhook_deliveries_endpoint_created
    ON webhook_deliveries (endpoint_id, created_at);

CREATE INDEX idx_webhook_deliveries_status_next
    ON webhook_deliveries (status, next_attempt_at);

CREATE INDEX idx_webhook_deliveries_event
    ON webhook_deliveries (event_id);