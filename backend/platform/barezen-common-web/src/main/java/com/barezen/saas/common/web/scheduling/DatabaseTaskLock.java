package com.barezen.saas.common.web.scheduling;

import java.time.Duration;
import java.time.Instant;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 基于数据库的定时任务认领锁。
 *
 * <p>多个实例同时扫描到期数据时，只有抢到锁的实例执行本轮任务。锁按任务名唯一，
 * 持有超时后其他实例可以接管，避免实例崩溃后任务永久停摆。</p>
 *
 * <p>使用服务自己的数据库，不引入额外中间件。锁表在首次使用时创建，
 * 与 Flyway 迁移互不影响。</p>
 */
public class DatabaseTaskLock {

    private static final Logger log = LoggerFactory.getLogger(DatabaseTaskLock.class);

    private final JdbcTemplate jdbcTemplate;
    private final String owner;
    private final Duration lease;
    private volatile boolean tableReady;

    public DatabaseTaskLock(DataSource dataSource, String owner, Duration lease) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.owner = owner;
        this.lease = lease;
    }

    /**
     * 尝试认领任务。已由其他实例持有且未超时返回 false。
     */
    public boolean tryAcquire(String taskName) {
        Instant now = Instant.now();
        java.sql.Timestamp lockedUntil = java.sql.Timestamp.from(now.plus(lease));
        java.sql.Timestamp nowTimestamp = java.sql.Timestamp.from(now);
        try {
            ensureTable();
            jdbcTemplate.update(
                    "insert into scheduler_locks (task_name, owner, locked_until) values (?, ?, ?)",
                    taskName, owner, lockedUntil);
            return true;
        } catch (DataIntegrityViolationException conflict) {
            // 任务名已存在：只有租约已过期的记录可以接管
            int updated = jdbcTemplate.update(
                    "update scheduler_locks set owner = ?, locked_until = ? "
                            + "where task_name = ? and locked_until < ?",
                    owner, lockedUntil, taskName, nowTimestamp);
            return updated > 0;
        } catch (RuntimeException exception) {
            // 锁表不可用时按未抢到处理，宁可跳过一轮也不重复执行
            log.warn("定时任务认领失败，跳过本轮: task={}", taskName, exception);
            return false;
        }
    }

    /**
     * 任务结束后释放锁，允许其他实例立即接管。
     */
    public void release(String taskName) {
        try {
            jdbcTemplate.update(
                    "update scheduler_locks set locked_until = ? where task_name = ? and owner = ?",
                    java.sql.Timestamp.from(Instant.now().minusSeconds(1)), taskName, owner);
        } catch (RuntimeException exception) {
            log.warn("定时任务释放锁失败: task={}", taskName, exception);
        }
    }

    private void ensureTable() {
        if (tableReady) {
            return;
        }
        jdbcTemplate.execute("create table if not exists scheduler_locks ("
                + "task_name varchar(100) primary key, "
                + "owner varchar(100) not null, "
                + "locked_until timestamp with time zone not null)");
        tableReady = true;
    }
}
