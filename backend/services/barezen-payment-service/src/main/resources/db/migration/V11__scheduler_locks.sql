-- 定时任务认领锁：多实例按任务名互斥，租约过期后可被其他实例接管。
CREATE TABLE IF NOT EXISTS scheduler_locks (
    task_name varchar(100) PRIMARY KEY,
    owner varchar(100) NOT NULL,
    locked_until timestamptz NOT NULL
);
