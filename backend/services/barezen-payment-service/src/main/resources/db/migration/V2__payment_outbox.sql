-- 支付事件 Outbox：与支付状态在同一事务内写入，由调度器可靠投递。
CREATE TABLE payment_outbox_events (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL UNIQUE,
    event_type varchar(100) NOT NULL,
    payload text NOT NULL,
    attempts int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    published_at timestamptz,
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_payment_outbox_due
    ON payment_outbox_events (next_attempt_at)
    WHERE published_at IS NULL;
