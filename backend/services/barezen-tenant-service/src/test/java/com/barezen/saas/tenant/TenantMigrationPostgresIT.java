package com.barezen.saas.tenant;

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
 * 租户服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>验证 V1 到 V7 全量脚本可执行、应用签名密钥列可容纳 AES-GCM 密文、
 * 重复迁移为空操作。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class TenantMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_tenant")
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
        MigrateResult first = flyway("tenant_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(5, first.migrationsExecuted,
                "生产迁移路径应有 V1/V3/V4/V6/V7 五个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement column = connection.prepareStatement(
                    "select character_maximum_length from information_schema.columns "
                            + "where table_schema = ? and table_name = 'applications' "
                            + "and column_name = 'api_secret'")) {
                column.setString(1, "tenant_migration");
                try (ResultSet rows = column.executeQuery()) {
                    rows.next();
                    assertTrue(rows.getInt(1) >= 512, "应用签名密钥列需容纳 AES-GCM 密文");
                }
            }
            try (PreparedStatement index = connection.prepareStatement(
                    "select count(*) from pg_indexes where schemaname = ? and indexname = ?")) {
                index.setString(1, "tenant_migration");
                index.setString(2, "uk_applications_api_key_hash");
                try (ResultSet rows = index.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "缺少 API Key 哈希唯一索引");
                }
            }
        }

        MigrateResult second = flyway("tenant_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(0, second.migrationsExecuted, "重复执行迁移应为空操作");
    }
}
