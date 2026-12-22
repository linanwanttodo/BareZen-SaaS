package com.barezen.saas.common.web.scheduling;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 定时任务锁配置。
 *
 * <p>有数据源的服务自动获得锁实例；没有数据源的服务（网关）不注册。
 * 使用定时任务的服务通过 {@code barezen.scheduling.lock-health-enabled=true}
 * 开启锁表健康检查。</p>
 */
@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnBean(DataSource.class)
public class TaskLockConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public DatabaseTaskLock databaseTaskLock(
            DataSource dataSource,
            MeterRegistry meterRegistry,
            @Value("${spring.application.name:service}") String applicationName) {
        String owner = applicationName + "-" + UUID.randomUUID();
        return new DatabaseTaskLock(dataSource, owner, Duration.ofMinutes(5), meterRegistry);
    }

    @Bean
    @ConditionalOnClass(HealthIndicator.class)
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "barezen.scheduling.lock-health-enabled", havingValue = "true")
    public SchedulerLockHealthIndicator schedulerLockHealthIndicator(DataSource dataSource) {
        return new SchedulerLockHealthIndicator(dataSource);
    }
}
