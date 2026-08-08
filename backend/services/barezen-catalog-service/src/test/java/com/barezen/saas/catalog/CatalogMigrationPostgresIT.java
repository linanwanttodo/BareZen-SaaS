package com.barezen.saas.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 目录服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 单元测试关闭 Flyway，部分唯一索引等 Postgres 方言 DDL 此前没有覆盖；
 * 这里用容器数据库验证 db/migration 全量脚本可执行、ACTIVE 价格部分唯一索引
 * 存在、重复迁移不产生重复数据。无 Docker 环境自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class CatalogMigrationPostgresIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_catalog")
                    .withUsername("barezen")
                    .withPassword(java.util.UUID.randomUUID().toString());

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
    void migrationScriptsApplyAndCreateActivePriceUniqueIndex() throws Exception {
        MigrateResult first = flyway("catalog_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(4, first.migrationsExecuted, "生产迁移路径应有 V1/V3/V4/V5 四个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement index = connection.prepareStatement(
                    "select count(*) from pg_indexes where schemaname = ? and indexname = ?")) {
                index.setString(1, "catalog_migration");
                index.setString(2, "idx_prices_plan_active");
                try (ResultSet rows = index.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1),
                            "缺少 ACTIVE 价格部分唯一索引 idx_prices_plan_active");
                }
            }
            try (PreparedStatement price = connection.prepareStatement(
                    "select count(*) from catalog_migration.prices where status = 'ACTIVE'")) {
                try (ResultSet rows = price.executeQuery()) {
                    rows.next();
                    assertEquals(0, rows.getInt(1), "生产迁移不应预置价格数据");
                }
            }
        }

        MigrateResult second = flyway("catalog_migration",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(0, second.migrationsExecuted, "重复执行迁移应为空操作");
    }

    @Test
    void migrationWithDevSeedsAppliesTogether() throws Exception {
        MigrateResult result = flyway("catalog_seed",
                "filesystem:" + dbRoot() + "/migration",
                "filesystem:" + dbRoot() + "/seed").migrate();

        assertEquals(5, result.migrationsExecuted,
                "迁移与种子共用版本号空间，五个脚本应全部应用");
        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement product = connection.prepareStatement(
                    "select tenant_id from catalog_seed.products limit 1")) {
                try (ResultSet rows = product.executeQuery()) {
                    assertTrue(rows.next(), "种子应创建演示产品");
                    assertEquals(java.util.UUID.fromString(
                                    "00000000-0000-0000-0000-0000000000f1"),
                            rows.getObject(1), "演示产品应归属平台保留租户");
                }
            }
        }
    }
}