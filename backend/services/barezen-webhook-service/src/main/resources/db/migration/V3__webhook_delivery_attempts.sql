-- 逐次投递记录：状态码、错误与时间，便于排查接收方响应。
CREATE TABLE webhook_delivery_attempts (
    id uuid PRIMARY KEY,
    delivery_id uuid NOT NULL REFERENCES webhook_deliveries (id),
    attempt int NOT NULL,
    success boolean NOT NULL,
    response_status int,
    error varchar(300),
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_webhook_delivery_attempts_delivery
    ON webhook_delivery_attempts (delivery_id, created_at);
