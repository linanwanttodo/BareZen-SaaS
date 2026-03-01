package com.barezen.saas.contracts.api.platform;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 服务自述信息。
 *
 * <p>数据来自 JDBC {@code DatabaseMetaData} 与 Flyway API，只返回非敏感信息。
 * 不包含 JDBC URL、主机、端口、用户名、密码、连接池参数或注册中心实例详情。</p>
 *
 * @param service                 服务名
 * @param version                 构建版本
 * @param environment             运行环境
 * @param startedAt               启动时间
 * @param databaseProduct         数据库产品名，数据库不可用时为 null
 * @param databaseVersion         数据库版本，数据库不可用时为 null
 * @param databaseCatalog         当前逻辑库名，数据库不可用时为 null
 * @param flywayCurrentVersion    当前迁移版本，没有迁移或数据库不可用时为 null
 * @param flywayPendingMigrations 待执行迁移数
 * @param flywayAppliedMigrations 已执行迁移数
 */
public record ServiceInfoResponse(
        String service,
        String version,
        String environment,
        Instant startedAt,
        String databaseProduct,
        String databaseVersion,
        String databaseCatalog,
        String flywayCurrentVersion,
        int flywayPendingMigrations,
        int flywayAppliedMigrations) {

    private static final Pattern SERVICE_NAME = Pattern.compile("^barezen-[a-z0-9-]+$");

    public ServiceInfoResponse {
        if (service == null || !SERVICE_NAME.matcher(service).matches()) {
            throw new IllegalArgumentException("服务名不合法");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("版本不能为空");
        }
        if (environment == null || environment.isBlank()) {
            throw new IllegalArgumentException("环境标识不能为空");
        }
        Objects.requireNonNull(startedAt, "startedAt");
        if (flywayPendingMigrations < 0 || flywayAppliedMigrations < 0) {
            throw new IllegalArgumentException("迁移数量不能为负数");
        }
    }
}
