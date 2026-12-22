package com.barezen.saas.subscription;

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
 * 订阅服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 单元测试关闭 Flyway，迁移脚本本身没有覆盖；这里用容器数据库验证
 * db/migration 全量脚本可执行、结账对账游标索引、任务锁表、Outbox 与订阅
 * 索引存在，重复迁移不产生重复数据。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class SubscriptionMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_subscription")
                    .withUsername("barezen")
                    .withPassword(UUID.randomUUID().toString());

    private static String dbRoot() {
        return System.getProperty("basedir", ".") + "/src/main/resources/db";
    }

    private static Flyway flyway(String schema) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("filesystem:" + dbRoot() + "/migration")
                .schemas(schema)
                .createSchemas(true)
                .load();
    }

    @Test
    void migrationScriptsApplyAndCreateKeyConstraints() throws Exception {
        MigrateResult first = flyway("subscription_migration").migrate();
        assertEquals(13, first.migrationsExecuted,
                "生产迁移路径应有 13 个脚本（V1、V3-V14）");

        try (Connection connection = POSTGRES.createConnection("")) {
            String reconcile = indexDefinition(connection,
                    "subscription_migration", "idx_checkout_sessions_reconcile");
            assertTrue(reconcile.contains("expires_at") && reconcile.contains("id"),
                    "结账对账游标索引列不正确");
            String outboxDue = indexDefinition(connection,
                    "subscription_migration", "idx_subscription_outbox_due");
            assertTrue(outboxDue.contains("WHERE"), "Outbox 到期索引应为部分索引");
            indexDefinition(connection, "subscription_migration",
                    "idx_subscriptions_status_updated");
            indexDefinition(connection, "subscription_migration",
                    "idx_subscription_events_type_detail");
            indexDefinition(connection, "subscription_migration",
                    "idx_subscription_payment_references_subscription");
            try (PreparedStatement refTable = connection.prepareStatement(
                    "select count(*) from information_schema.tables "
                            + "where table_schema = ? "
                            + "and table_name = 'subscription_payment_references'")) {
                refTable.setString(1, "subscription_migration");
                try (ResultSet rows = refTable.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "缺少支付引用占用表");
                }
            }

            try (PreparedStatement lockTable = connection.prepareStatement(
                    "select count(*) from information_schema.tables "
                            + "where table_schema = ? and table_name = 'scheduler_locks'")) {
                lockTable.setString(1, "subscription_migration");
                try (ResultSet rows = lockTable.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "缺少定时任务锁表");
                }
            }
        }

        MigrateResult second = flyway("subscription_migration").migrate();
        assertEquals(0, second.migrationsExecuted, "重复执行迁移应为空操作");
    }

    private static String indexDefinition(Connection connection, String schema, String indexName)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "select indexdef from pg_indexes where schemaname = ? and indexname = ?")) {
            statement.setString(1, schema);
            statement.setString(2, indexName);
            try (ResultSet rows = statement.executeQuery()) {
                assertTrue(rows.next(), "缺少索引: " + indexName);
                return rows.getString(1);
            }
        }
    }
}
