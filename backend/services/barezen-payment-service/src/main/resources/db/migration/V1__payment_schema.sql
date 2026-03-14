-- Payment 服务基础表：支付意图与退款。
-- 租户、客户与订阅分布在其他服务的数据库中，这里只按 ID 引用，不建立跨库外键。
-- 支付与退款属于交易数据，不预置任何 seed。
CREATE TABLE payment_intents (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    customer_id uuid NOT NULL,
    subscription_id uuid,
    amount bigint NOT NULL,
    currency char(3) NOT NULL,
    status varchar(30) NOT NULL,
    provider varchar(30) NOT NULL,
    provider_reference varchar(100),
    description varchar(200),
    idempotency_key varchar(100) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);

CREATE TABLE refunds (
    id uuid PRIMARY KEY,
    payment_intent_id uuid NOT NULL REFERENCES payment_intents (id),
    amount bigint NOT NULL,
    status varchar(20) NOT NULL,
    reason varchar(200),
    idempotency_key varchar(100) NOT NULL UNIQUE,
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_payment_intents_customer_id ON payment_intents (customer_id);
CREATE INDEX idx_payment_intents_status ON payment_intents (status);
CREATE INDEX idx_refunds_payment_intent_id ON refunds (payment_intent_id);