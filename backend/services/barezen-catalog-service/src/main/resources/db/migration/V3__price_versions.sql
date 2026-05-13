-- 价格支持版本历史：删除同套餐同币种唯一约束，改为"每种组合只允许一个 ACTIVE 价格"。
-- 旧价格归档（ARCHIVED）后保留在库中，新价格可重新创建。
ALTER TABLE prices DROP CONSTRAINT prices_plan_id_currency_type_key;

CREATE INDEX idx_prices_plan_active ON prices (plan_id, currency, type)
    WHERE status = 'ACTIVE';
