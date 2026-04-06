-- 退款失败原因只保存安全文案，不保存渠道响应体。
ALTER TABLE refunds
    ADD COLUMN last_error varchar(300);
