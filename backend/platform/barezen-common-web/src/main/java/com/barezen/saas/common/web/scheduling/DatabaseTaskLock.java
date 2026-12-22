package com.barezen.saas.common.web.scheduling;

import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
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
 *
 * <p>通过 {@link #runIfAcquired} 执行任务时，后台按租约的三分之一周期续租，
 * 长任务不会被其他实例中途接管。</p>
 */
public class DatabaseTaskLock implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(DatabaseTaskLock.class);

    private final JdbcTemplate jdbcTemplate;
    private final String owner;
    private final Duration lease;
    private final Duration renewInterval;
    private final MeterRegistry meterRegistry;
    private final ScheduledExecutorService heartbeatExecutor;

    public DatabaseTaskLock(DataSource dataSource, String owner, Duration lease,
                            MeterRegistry meterRegistry) {
        this(dataSource, owner, lease, defaultRenewInterval(lease), meterRegistry);
    }

    public DatabaseTaskLock(DataSource dataSource, String owner, Duration lease,
                            Duration renewInterval, MeterRegistry meterRegistry) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.owner = owner;
        this.lease = lease;
        this.renewInterval = renewInterval;
        this.meterRegistry = meterRegistry;
        this.heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "barezen-lock-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
    }

    private static Duration defaultRenewInterval(Duration lease) {
        Duration interval = lease.dividedBy(3);
        return interval.isZero() ? Duration.ofMillis(1) : interval;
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
     * 认领任务并在执行期间续租，结束后释放锁。未抢到锁返回 false。
     */
    public boolean runIfAcquired(String taskName, Runnable action) {
        if (!tryAcquire(taskName)) {
            return false;
        }
        Lease leaseGuard = new Lease(taskName);
        ScheduledFuture<?> renewal = heartbeatExecutor.scheduleAtFixedRate(
                leaseGuard::renew, renewInterval.toMillis(), renewInterval.toMillis(),
                TimeUnit.MILLISECONDS);
        try {
            action.run();
        } finally {
            renewal.cancel(false);
            leaseGuard.end();
        }
        return true;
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

    @Override
    public void close() {
        heartbeatExecutor.shutdownNow();
    }

    /**
     * 单次任务持有的租约。续租与释放共用同一监视器，避免释放后被在途续租重新延长。
     */
    private final class Lease {

        private final String taskName;
        private boolean active = true;

        private Lease(String taskName) {
            this.taskName = taskName;
        }

        private synchronized void renew() {
            if (!active) {
                return;
            }
            try {
                int updated = jdbcTemplate.update(
                        "update scheduler_locks set locked_until = ? where task_name = ? and owner = ?",
                        Timestamp.from(Instant.now().plus(lease)), taskName, owner);
                if (updated == 0) {
                    active = false;
                    meterRegistry.counter("barezen.scheduler.lock.lost", "task", taskName).increment();
                    log.error("定时任务锁已丢失，停止续租: task={}", taskName);
                }
            } catch (RuntimeException exception) {
                recordFailure(taskName, "renew", exception);
            }
        }

        private synchronized void end() {
            active = false;
            DatabaseTaskLock.this.release(taskName);
        }
    }
}
