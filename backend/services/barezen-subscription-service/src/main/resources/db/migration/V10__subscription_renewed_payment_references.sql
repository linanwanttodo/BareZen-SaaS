-- 续费支付引用历史：同一支付意图不能重复延长订阅周期。
-- 存量行用最近一次支付引用回填；上线后每次续费追加。
ALTER TABLE subscriptions ADD COLUMN renewed_payment_references varchar(4000);
UPDATE subscriptions
SET renewed_payment_references = last_payment_reference
WHERE last_payment_reference IS NOT NULL AND last_payment_reference <> '';
