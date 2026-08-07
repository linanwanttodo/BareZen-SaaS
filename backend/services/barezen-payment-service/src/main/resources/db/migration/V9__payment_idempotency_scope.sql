-- 幂等键改为租户内唯一：不同租户可以使用同一调用方幂等键，
-- 防止一个租户用另一租户的幂等键抢占冲突。
ALTER TABLE payment_intents DROP CONSTRAINT IF EXISTS payment_intents_idempotency_key_key;

CREATE UNIQUE INDEX uk_payment_intents_tenant_key
    ON payment_intents (tenant_id, idempotency_key);