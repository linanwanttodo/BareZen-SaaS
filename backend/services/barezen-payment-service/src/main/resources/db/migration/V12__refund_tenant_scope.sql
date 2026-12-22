-- 退款表增加租户列，并把全局幂等键改为租户内唯一。
ALTER TABLE refunds ADD COLUMN IF NOT EXISTS tenant_id uuid;

UPDATE refunds r
SET tenant_id = i.tenant_id
FROM payment_intents i
WHERE r.payment_intent_id = i.id
  AND r.tenant_id IS NULL;

ALTER TABLE refunds ALTER COLUMN tenant_id SET NOT NULL;

ALTER TABLE refunds DROP CONSTRAINT IF EXISTS refunds_idempotency_key_key;

CREATE UNIQUE INDEX IF NOT EXISTS uk_refunds_tenant_idempotency
    ON refunds (tenant_id, idempotency_key);

CREATE INDEX IF NOT EXISTS idx_refunds_tenant_payment_intent
    ON refunds (tenant_id, payment_intent_id);
