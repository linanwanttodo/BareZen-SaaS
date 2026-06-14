-- 退款状态机：PENDING 预占额度，渠道对账后转成功或失败。
ALTER TABLE refunds ADD COLUMN provider_reference varchar(100);

CREATE INDEX idx_refunds_status_next_retry
    ON refunds (status, next_retry_at);
