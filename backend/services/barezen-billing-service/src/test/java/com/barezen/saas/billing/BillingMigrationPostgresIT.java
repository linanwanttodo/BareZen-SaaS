package com.barezen.saas.billing;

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
 * 账单服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 单元测试关闭 Flyway，迁移脚本本身没有覆盖；这里用容器数据库验证
 * db/migration 全量脚本可执行、周期账单与退款冲正部分唯一索引存在、
 * 计数器种子齐全、重复迁移不产生重复数据。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class BillingMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_billing")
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
        MigrateResult first = flyway("billing_migration").migrate();
        assertEquals(6, first.migrationsExecuted,
                "生产迁移路径应有 V1-V6 六个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            String subscriptionPeriod = indexDefinition(connection,
                    "billing_migration", "uk_invoices_subscription_period");
            assertTrue(subscriptionPeriod.contains("UNIQUE")
                            && subscriptionPeriod.contains("WHERE"),
                    "缺少订阅周期账单部分唯一索引");
            String refundedRefund = indexDefinition(connection,
                    "billing_migration", "uk_invoices_refunded_refund_id");
            assertTrue(refundedRefund.contains("UNIQUE")
                            && refundedRefund.contains("WHERE"),
                    "缺少退款冲正部分唯一索引");

            try (PreparedStatement counters = connection.prepareStatement(
                    "select count(*) from billing_migration.invoice_counters "
                            + "where period between '202001' and '204012'")) {
                try (ResultSet rows = counters.executeQuery()) {
                    rows.next();
                    assertEquals(252, rows.getInt(1), "2020-2040 期间计数器应全部预置");
                }
            }
            try (PreparedStatement seed = connection.prepareStatement(
                    "select next_value from billing_migration.invoice_counters "
                            + "where period = '202601'")) {
                try (ResultSet rows = seed.executeQuery()) {
                    assertTrue(rows.next(), "缺少 202601 期间计数器");
                    assertEquals(1L, rows.getLong(1));
                }
            }
        }

        MigrateResult second = flyway("billing_migration").migrate();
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
