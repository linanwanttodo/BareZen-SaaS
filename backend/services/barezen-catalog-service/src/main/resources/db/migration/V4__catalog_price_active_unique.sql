-- 每种套餐、币种、类型最多一条 ACTIVE 价格，并发创建由数据库唯一索引兜底。
DROP INDEX IF EXISTS idx_prices_plan_active;

CREATE UNIQUE INDEX idx_prices_plan_active
    ON prices (plan_id, currency, type)
    WHERE status = 'ACTIVE';
