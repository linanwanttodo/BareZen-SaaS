-- 权益乐观锁：恢复/撤销与并发扣减冲突时失败而不是覆盖已用配额。
ALTER TABLE customer_entitlements
    ADD COLUMN version bigint NOT NULL DEFAULT 0;
