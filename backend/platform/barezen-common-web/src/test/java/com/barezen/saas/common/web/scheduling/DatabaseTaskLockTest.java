package com.barezen.saas.common.web.scheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class DatabaseTaskLockTest {

    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    private DataSource dataSource() {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:tasklock-" + UUID.randomUUID()
                        + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa", "");
    }

    private void createTable(DataSource dataSource) {
        new JdbcTemplate(dataSource).execute(
                "create table scheduler_locks ("
                        + "task_name varchar(100) primary key, "
                        + "owner varchar(100) not null, "
                        + "locked_until timestamp with time zone not null)");
    }

    @Test
    void onlyOneOwnerCanHoldLockAndReleaseAllowsTakeOver() {
        DataSource dataSource = dataSource();
        createTable(dataSource);
        DatabaseTaskLock first = new DatabaseTaskLock(
                dataSource, "instance-a", Duration.ofMinutes(5), meterRegistry);
        DatabaseTaskLock second = new DatabaseTaskLock(
                dataSource, "instance-b", Duration.ofMinutes(5), meterRegistry);

        assertTrue(first.tryAcquire("subscription-renewal"));
        assertFalse(second.tryAcquire("subscription-renewal"));

        first.release("subscription-renewal");
        assertTrue(second.tryAcquire("subscription-renewal"));
    }

    @Test
    void expiredLeaseCanBeTakenOver() throws InterruptedException {
        DataSource dataSource = dataSource();
        createTable(dataSource);
        DatabaseTaskLock first = new DatabaseTaskLock(
                dataSource, "instance-a", Duration.ofMillis(30), meterRegistry);
        DatabaseTaskLock second = new DatabaseTaskLock(
                dataSource, "instance-b", Duration.ofMinutes(5), meterRegistry);

        assertTrue(first.tryAcquire("webhook-retry"));
        Thread.sleep(80);
        assertTrue(second.tryAcquire("webhook-retry"));
    }

    @Test
    void missingTableFailsLoudlyWithoutRuntimeDdl() {
        DataSource dataSource = dataSource();
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        DatabaseTaskLock lock = new DatabaseTaskLock(
                dataSource, "instance-a", Duration.ofMinutes(5), meterRegistry);

        assertThrows(RuntimeException.class, () -> lock.tryAcquire("refund-retry"));

        assertEquals(1.0, meterRegistry.get("barezen.scheduler.lock.failures")
                .tags("task", "refund-retry", "operation", "acquire")
                .counter().count());
        assertEquals(0, jdbcTemplate.queryForObject(
                "select count(*) from information_schema.tables "
                        + "where table_name = 'SCHEDULER_LOCKS'",
                Integer.class));
    }

    @Test
    void healthIndicatorReflectsLockTableAvailability() {
        DataSource missing = dataSource();
        assertEquals(Status.DOWN,
                new SchedulerLockHealthIndicator(missing).health().getStatus());

        DataSource ready = dataSource();
        createTable(ready);
        assertEquals(Status.UP,
                new SchedulerLockHealthIndicator(ready).health().getStatus());
    }
}
