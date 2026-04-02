-- 订阅事件 Outbox：与订阅状态在同一事务内写入，由调度器可靠投递。
CREATE TABLE subscription_outbox_events (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL UNIQUE,
    event_type varchar(100) NOT NULL,
    payload text NOT NULL,
    attempts int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    published_at timestamptz,
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_subscription_outbox_due
    ON subscription_outbox_events (next_attempt_at)
    WHERE published_at IS NULL;
