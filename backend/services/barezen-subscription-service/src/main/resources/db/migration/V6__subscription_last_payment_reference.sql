-- 记录最近一次续费使用的支付引用，同一引用重复续费按幂等返回。
ALTER TABLE subscriptions
    ADD COLUMN last_payment_reference varchar(100);
