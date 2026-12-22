-- 支付引用全局唯一占用：同一支付意图不能用于两个订阅的结账或续费。
CREATE TABLE subscription_payment_references (
    payment_reference varchar(100) PRIMARY KEY,
    tenant_id uuid NOT NULL,
    subscription_id uuid NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_subscription_payment_references_subscription
    ON subscription_payment_references (subscription_id);

-- 历史已使用的支付引用回填，避免升级后旧引用被再次使用。
INSERT INTO subscription_payment_references (payment_reference, tenant_id, subscription_id, created_at)
SELECT DISTINCT ON (ref) ref, tenant_id, id, created_at
FROM (
    SELECT last_payment_reference AS ref, tenant_id, id, created_at
    FROM subscriptions
    WHERE last_payment_reference IS NOT NULL AND btrim(last_payment_reference) <> ''
    UNION ALL
    SELECT btrim(unnest(string_to_array(renewed_payment_references, ','))) AS ref,
           tenant_id, id, created_at
    FROM subscriptions
    WHERE renewed_payment_references IS NOT NULL AND btrim(renewed_payment_references) <> ''
) refs
WHERE ref IS NOT NULL AND ref <> ''
ON CONFLICT (payment_reference) DO NOTHING;
