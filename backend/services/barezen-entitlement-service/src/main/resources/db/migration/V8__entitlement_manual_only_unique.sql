-- 多订阅修复：V6 的全量唯一索引会让同一客户两个订阅在同一功能同一周期起点
-- 触发唯一键冲突，与 V4 的「按订阅隔离授予与撤销」设计矛盾。
-- 改为部分索引：只约束手工授予（subscription_id IS NULL）；
-- 订阅维度继续使用 V4 的 uk_customer_entitlements_sub_period。

DROP INDEX IF EXISTS uk_customer_entitlements_tenant_period;

CREATE UNIQUE INDEX uk_customer_entitlements_tenant_period
    ON customer_entitlements (tenant_id, customer_id, feature_code, period_start)
    WHERE subscription_id IS NULL;
