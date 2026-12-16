package com.barezen.saas.identity;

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
 * 身份服务迁移在真实 PostgreSQL 上的可执行性。
 *
 * <p>H2 测试普遍关闭 Flyway，迁移脚本本身没有覆盖；这里用容器数据库验证
 * db/migration 全量脚本可执行、V6 平台管理员自举就位、重复迁移不产生重复数据。
 * 无 Docker 环境自动跳过。</p>
 *
 * <p>failsafe 的类路径放的是 Spring Boot 重打包后的 jar，脚本在 BOOT-INF 内
 * 无法按普通资源扫描，因此直接用源目录的 filesystem 位置。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class IdentityMigrationPostgresIT {

    private static final String PLATFORM_ADMIN = "PLATFORM_ADMIN";
    private static final String PLATFORM_READ = "PLATFORM.SYSTEM.READ";

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_identity")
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
    void migrationScriptsApplyAndBootstrapPlatformAdmin() throws Exception {
        MigrateResult first = flyway("migration_core",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(5, first.migrationsExecuted,
                "生产迁移路径应有 V1/V3/V6/V7/V8 五个脚本");

        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement role = connection.prepareStatement("select id from migration_core.roles where code = ?")) {
                role.setString(1, PLATFORM_ADMIN);
                try (ResultSet rows = role.executeQuery()) {
                    assertTrue(rows.next(), "缺少 PLATFORM_ADMIN 角色");
                    assertEquals(UUID.fromString("00000000-0000-0000-0000-000000000002"),
                            rows.getObject(1));
                    assertEquals(false, rows.next(), "自举角色不应重复");
                }
            }
            try (PreparedStatement permission = connection.prepareStatement("select count(*) from migration_core.permissions where code = ?")) {
                permission.setString(1, PLATFORM_READ);
                try (ResultSet rows = permission.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "缺少 PLATFORM.SYSTEM.READ 权限");
                }
            }
            try (PreparedStatement link = connection.prepareStatement("select count(*) from migration_core.role_permissions rp join migration_core.roles r on r.id = rp.role_id join migration_core.permissions p on p.id = rp.permission_id where r.code = ? and p.code = ?")) {
                link.setString(1, PLATFORM_ADMIN);
                link.setString(2, PLATFORM_READ);
                try (ResultSet rows = link.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "角色权限关联应有且只有一条");
                }
            }
        }

        MigrateResult second = flyway("migration_core",
                "filesystem:" + dbRoot() + "/migration").migrate();
        assertEquals(0, second.migrationsExecuted, "重复执行迁移应为空操作");
    }

    @Test
    void migrationWithDevSeedsAppliesTogether() throws Exception {
        MigrateResult result = flyway("migration_seed",
                "filesystem:" + dbRoot() + "/migration",
                "filesystem:" + dbRoot() + "/seed").migrate();

        assertEquals(8, result.migrationsExecuted,
                "迁移与种子共用版本号空间，八个脚本应全部应用");
        try (Connection connection = POSTGRES.createConnection("")) {
            try (PreparedStatement role = connection.prepareStatement("select count(*) from migration_seed.roles where code = ?")) {
                role.setString(1, "ADMIN");
                try (ResultSet rows = role.executeQuery()) {
                    rows.next();
                    assertEquals(1, rows.getInt(1), "开发种子应创建 ADMIN 角色");
                }
            }
        }
    }
}
