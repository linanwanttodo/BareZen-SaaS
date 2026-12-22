package com.barezen.saas.common.web.scheduling;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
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
 * <p>锁表由各服务的 Flyway 迁移创建，运行期不再执行 DDL。只有“锁已被其他实例持有”
 * 返回 false；锁基础设施故障会记录错误指标并抛出，不再静默跳过任务。</p>
 */
public class DatabaseTaskLock {

    private static final Logger log = LoggerFactory.getLogger(DatabaseTaskLock.class);

    private final JdbcTemplate jdbcTemplate;
    private final String owner;
    private final Duration lease;
    private final MeterRegistry meterRegistry;

    public DatabaseTaskLock(DataSource dataSource, String owner, Duration lease,
                            MeterRegistry meterRegistry) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.owner = owner;
        this.lease = lease;
        this.meterRegistry = meterRegistry;
    }

    /**
     * 尝试认领任务。已由其他实例持有且未超时返回 false。
     */
    public boolean tryAcquire(String taskName) {
        Instant now = Instant.now();
        Timestamp lockedUntil = Timestamp.from(now.plus(lease));
        Timestamp nowTimestamp = Timestamp.from(now);
        try {
            try {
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
            }
        } catch (RuntimeException exception) {
            recordFailure(taskName, "acquire", exception);
            throw exception;
        }
    }

    /**
     * 任务结束后释放锁，允许其他实例立即接管。
     */
    public void release(String taskName) {
        try {
            jdbcTemplate.update(
                    "update scheduler_locks set locked_until = ? where task_name = ? and owner = ?",
                    Timestamp.from(Instant.now().minusSeconds(1)), taskName, owner);
        } catch (RuntimeException exception) {
            recordFailure(taskName, "release", exception);
        }
    }

    private void recordFailure(String taskName, String operation, RuntimeException exception) {
        meterRegistry.counter("barezen.scheduler.lock.failures",
                "task", taskName, "operation", operation).increment();
        log.error("定时任务锁操作失败: task={}, operation={}", taskName, operation, exception);
    }
}
