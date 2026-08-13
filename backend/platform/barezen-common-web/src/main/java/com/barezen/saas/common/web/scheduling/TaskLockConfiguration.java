package com.barezen.saas.common.web.scheduling;

import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 定时任务锁配置。
 *
 * <p>有数据源的服务自动获得锁实例；没有数据源的服务（网关）不注册。</p>
 */
@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnBean(DataSource.class)
public class TaskLockConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public DatabaseTaskLock databaseTaskLock(
            DataSource dataSource,
            @Value("${spring.application.name:service}") String applicationName) {
        String owner = applicationName + "-" + UUID.randomUUID();
        return new DatabaseTaskLock(dataSource, owner, Duration.ofMinutes(5));
    }
}
