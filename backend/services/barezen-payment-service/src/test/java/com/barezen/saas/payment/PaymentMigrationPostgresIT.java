package com.barezen.saas.payment;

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
 * 支付服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 单元测试关闭 Flyway，迁移脚本本身没有覆盖；这里用容器数据库验证
 * db/migration 全量脚本可执行、支付与退款幂等唯一索引、渠道引用唯一索引、
 * Outbox 部分索引与租户列存在，重复迁移不产生重复数据。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class PaymentMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_payment")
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
        MigrateResult first = flyway("payment_migration").migrate();
        assertEquals(12, first.migrationsExecuted,
                "生产迁移路径应有 V1-V12 十二个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            String intentTenantKey = indexDefinition(connection,
                    "payment_migration", "uk_payment_intents_tenant_key");
            assertTrue(intentTenantKey.contains("UNIQUE"),
                    "支付意图幂等键应为租户内唯一索引");
            String providerReference = indexDefinition(connection,
                    "payment_migration", "uk_payment_intents_provider_reference");
            assertTrue(providerReference.contains("UNIQUE")
                            && providerReference.contains("WHERE"),
                    "渠道引用应为部分唯一索引");
            String refundTenantKey = indexDefinition(connection,
                    "payment_migration", "uk_refunds_tenant_idempotency");
            assertTrue(refundTenantKey.contains("UNIQUE"),
                    "退款幂等键应为租户内唯一索引");
            String outboxDue = indexDefinition(connection,
                    "payment_migration", "idx_payment_outbox_due");
            assertTrue(outboxDue.contains("WHERE"), "Outbox 到期索引应为部分索引");
            indexDefinition(connection, "payment_migration", "idx_refunds_tenant_payment_intent");

            assertEquals(0, constraintCount(connection, "payment_migration",
                    "payment_intents_idempotency_key_key"),
                    "旧的支付意图全局唯一约束应已删除");
            assertEquals(0, constraintCount(connection, "payment_migration",
                    "refunds_idempotency_key_key"),
                    "旧的退款全局唯一约束应已删除");
            try (PreparedStatement column = connection.prepareStatement(
                    "select is_nullable from information_schema.columns "
                            + "where table_schema = ? and table_name = 'refunds' "
                            + "and column_name = 'tenant_id'")) {
                column.setString(1, "payment_migration");
                try (ResultSet rows = column.executeQuery()) {
                    assertTrue(rows.next(), "refunds 缺少 tenant_id 列");
                    assertEquals("NO", rows.getString(1), "refunds.tenant_id 应为非空");
                }
            }
        }

        MigrateResult second = flyway("payment_migration").migrate();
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

    private static int constraintCount(Connection connection, String schema, String constraintName)
            throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "select count(*) from information_schema.table_constraints "
                        + "where constraint_schema = ? and constraint_name = ?")) {
            statement.setString(1, schema);
            statement.setString(2, constraintName);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }
}
