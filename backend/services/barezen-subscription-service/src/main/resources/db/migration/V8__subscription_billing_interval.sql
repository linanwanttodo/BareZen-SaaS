-- 订阅周期改为日历感知：续费按创建时的计费周期加自然月或自然年，
-- 不再按首期时长顺延固定天数（月付周年日逐年漂移）。
-- 周期值落库，续费不反查目录服务：价格归档或目录不可用不影响续费。
-- 系统未上线，存量行按 MONTH/1 兜底；上线后新增行都在创建时写入真实值。
ALTER TABLE subscriptions
    ADD COLUMN billing_interval varchar(10) NOT NULL DEFAULT 'MONTH',
    ADD COLUMN interval_count integer NOT NULL DEFAULT 1;
