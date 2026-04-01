-- 预置 2020-01 到 2040-12 的期间计数器，避免首次出账时并发插入主键冲突。
-- 范围外的期间仍走“先查后插”，需要扩容时新增迁移。
INSERT INTO invoice_counters (period, next_value)
SELECT to_char(month_start, 'YYYYMM'), 1
FROM generate_series(
        DATE '2020-01-01',
        DATE '2040-12-01',
        INTERVAL '1 month') AS month_start
ON CONFLICT (period) DO NOTHING;
