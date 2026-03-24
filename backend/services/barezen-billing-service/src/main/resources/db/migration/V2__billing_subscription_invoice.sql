-- 订阅周期账单幂等：同一订阅同一周期只允许一张账单。
CREATE UNIQUE INDEX uk_invoices_subscription_period
    ON invoices (subscription_id, period_start)
    WHERE subscription_id IS NOT NULL;
