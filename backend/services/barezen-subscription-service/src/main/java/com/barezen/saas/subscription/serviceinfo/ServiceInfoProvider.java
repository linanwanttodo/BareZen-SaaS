package com.barezen.saas.subscription.serviceinfo;

import com.barezen.saas.contracts.api.platform.ServiceInfoResponse;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Instant;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 服务自述信息。
 *
 * <p>数据库信息来自 JDBC {@link DatabaseMetaData}，迁移信息来自 Flyway API。
 * 不返回 JDBC URL、主机、端口、用户名、密码、连接池参数或注册中心实例详情。</p>
 */
@Component
public class ServiceInfoProvider {

    private static final Logger log = LoggerFactory.getLogger(ServiceInfoProvider.class);
    private static final String SERVICE_NAME = "barezen-subscription-service";

    private final DataSource dataSource;
    private final ObjectProvider<Flyway> flywayProvider;
    private final Environment environment;
    private final String version;
    private final Instant startedAt = Instant.now();

    public ServiceInfoProvider(DataSource dataSource,
                               ObjectProvider<Flyway> flywayProvider,
                               Environment environment,
                               @Value("${info.app.version:1.0.0-SNAPSHOT}") String version) {
        this.dataSource = dataSource;
        this.flywayProvider = flywayProvider;
        this.environment = environment;
        this.version = version;
    }

    /**
     * 读取当前服务信息。数据库不可用时对应字段为 null，不伪造数据。
     */
    public ServiceInfoResponse current() {
        String product = null;
        String databaseVersion = null;
        String catalog = null;
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            product = metadata.getDatabaseProductName();
            databaseVersion = metadata.getDatabaseProductVersion();
            catalog = connection.getCatalog();
        } catch (SQLException exception) {
            log.warn("读取数据库元数据失败: {}", exception.getMessage());
        }

        String flywayVersion = null;
        int pending = 0;
        int applied = 0;
        Flyway flyway = flywayProvider.getIfAvailable();
        if (flyway != null) {
            try {
                MigrationInfoService info = flyway.info();
                MigrationInfo current = info.current();
                flywayVersion = current == null || current.getVersion() == null
                        ? null : current.getVersion().getVersion();
                pending = info.pending().length;
                applied = info.applied().length;
            } catch (RuntimeException exception) {
                log.warn("读取 Flyway 迁移状态失败: {}", exception.getMessage());
            }
        }

        String[] profiles = environment.getActiveProfiles();
        String profile = profiles.length > 0 ? profiles[0] : "default";
        return new ServiceInfoResponse(SERVICE_NAME, version, profile, startedAt,
                product, databaseVersion, catalog, flywayVersion, pending, applied);
    }
}
