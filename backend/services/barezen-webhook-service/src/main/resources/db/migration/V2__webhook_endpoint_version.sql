-- 端点乐观锁：并发轮换密钥时只有一个请求成功，其余返回冲突。
ALTER TABLE webhook_endpoints
    ADD COLUMN version bigint NOT NULL DEFAULT 0;
