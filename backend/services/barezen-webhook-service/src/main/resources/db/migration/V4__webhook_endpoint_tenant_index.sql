-- 事件消费按租户查询端点，补充租户索引。
CREATE INDEX idx_webhook_endpoints_tenant
    ON webhook_endpoints (tenant_id, created_at);
