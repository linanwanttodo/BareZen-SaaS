package com.barezen.saas.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Webhook 服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 单元测试关闭 Flyway，迁移脚本本身此前没有真实数据库覆盖；
 * 这里用容器数据库验证 db/migration 全量脚本可执行、端点事件唯一约束与
 * 租户索引存在、重复迁移不产生重复数据。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class WebhookMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_webhook")
                    .withUsername("barezen")
                    .withPassword(UUID.randomUUID().toString());

    private static String dbRoot() {
        return System.getProperty("basedir", ".") + "/src/main/resources/db";
    }

    private static Flyway flyway(String schema, String... locations) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations(locations)
                .schemas(schema)
                .createSchemas(true)
                .load();
    }

    @Test
    void migrationScriptsApplyAndCreateKeyConstraints() throws Exception {
        MigrateResult first = flyway("webhook_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(6, first.migrationsExecuted,
                "生产迁移路径应有 V1 到 V6 六个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement constraint = connection.prepareStatement(
                    "select count(*) from information_schema.table_constraints "
                            + "where constraint_schema = ? and constraint_name = ?")) {
                constraint.setString(1, "webhook_migration");
                constraint.setString(2, "uk_webhook_deliveries_endpoint_event");
                try (ResultSet rows = constraint.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1),
                            "缺少端点与事件的投递唯一约束");
                }
            }
            try (PreparedStatement index = connection.prepareStatement(
                    "select count(*) from pg_indexes where schemaname = ? and indexname = ?")) {
                index.setString(1, "webhook_migration");
                index.setString(2, "idx_webhook_endpoints_tenant");
                try (ResultSet rows = index.executeQuery()) {
                    rows.next();
                    assertTrue(rows.getInt(1) >= 1, "缺少端点租户索引");
                }
            }
            try (PreparedStatement lockTable = connection.prepareStatement(
                    "select count(*) from information_schema.tables "
                            + "where table_schema = ? and table_name = 'scheduler_locks'")) {
                lockTable.setString(1, "webhook_migration");
                try (ResultSet rows = lockTable.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "缺少定时任务锁表");
                }
            }
            try (PreparedStatement secretColumn = connection.prepareStatement(
                    "select character_maximum_length from information_schema.columns "
                            + "where table_schema = ? and table_name = 'webhook_endpoints' "
                            + "and column_name = 'secret'")) {
                secretColumn.setString(1, "webhook_migration");
                try (ResultSet rows = secretColumn.executeQuery()) {
                    rows.next();
                    assertTrue(rows.getInt(1) >= 512,
                            "端点密钥列需容纳 AES-GCM 密文");
                }
            }
        }

        MigrateResult second = flyway("webhook_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(0, second.migrationsExecuted, "重复执行迁移应为空操作");
    }
}