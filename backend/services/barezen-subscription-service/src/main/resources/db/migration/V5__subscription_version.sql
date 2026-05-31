-- 订阅乐观锁：并发状态机写入冲突时返回失败而不是静默覆盖。
ALTER TABLE subscriptions
    ADD COLUMN version bigint NOT NULL DEFAULT 0;
