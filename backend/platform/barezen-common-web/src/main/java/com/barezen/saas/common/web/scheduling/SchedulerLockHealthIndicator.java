package com.barezen.saas.common.web.scheduling;

import javax.sql.DataSource;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 定时任务锁表健康检查。
 *
 * <p>锁表缺失或不可访问时返回 DOWN，避免定时任务静默停摆。</p>
 */
public class SchedulerLockHealthIndicator implements HealthIndicator {

    private final JdbcTemplate jdbcTemplate;

    public SchedulerLockHealthIndicator(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public Health health() {
        try {
            jdbcTemplate.queryForObject("select count(*) from scheduler_locks", Long.class);
            return Health.up().build();
        } catch (RuntimeException exception) {
            return Health.down()
                    .withDetail("error", exception.getClass().getSimpleName())
                    .build();
        }
    }
}
