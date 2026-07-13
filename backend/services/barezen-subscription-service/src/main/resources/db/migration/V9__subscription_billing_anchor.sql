-- 续费保留起订日锚点：月末起订的订阅按原日号推算下个周期，
-- 避免 1 月 31 日起订后永久落在 28 日。
-- 存量行没有锚点，按当前周期的起订日号回填；未上线前数据量为零。
ALTER TABLE subscriptions ADD COLUMN billing_anchor_day integer;
UPDATE subscriptions
SET billing_anchor_day = EXTRACT(DAY FROM current_period_start AT TIME ZONE 'UTC');
UPDATE subscriptions SET billing_anchor_day = 1 WHERE billing_anchor_day IS NULL;
ALTER TABLE subscriptions ALTER COLUMN billing_anchor_day SET NOT NULL;
