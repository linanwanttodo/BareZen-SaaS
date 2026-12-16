package com.barezen.saas.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.identity.rbac.PermissionEntity;
import com.barezen.saas.identity.rbac.PermissionRepository;
import com.barezen.saas.identity.rbac.RbacService;
import com.barezen.saas.identity.rbac.RolePermissionEntity;
import com.barezen.saas.identity.rbac.RolePermissionRepository;
import com.barezen.saas.identity.user.RoleEntity;
import com.barezen.saas.identity.user.RoleRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 平台管理员自举迁移。
 *
 * <p>只加载 db/migration（不加载开发种子），验证生产路径下 PLATFORM_ADMIN 角色、
 * 平台状态权限与角色权限关联都已就位，否则网关永远返回 403。
 * 表结构由 JPA 先建，Flyway 从 V5 之后开始应用，跳过 H2 不支持的 timestamptz 建表语句。</p>
 */
@SpringBootTest(properties = {
        "spring.profiles.active=dev",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.config.import=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.datasource.url=jdbc:h2:mem:identitybootstrap;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "management.server.port=0",
        "barezen.security.trust-incoming-trace-parent=false",
                "barezen.identity.jwt-secret=test-identity-jwt-secret-0123456789abcdef"
})
class PlatformAdminBootstrapMigrationTest {

    private static final String MIGRATION_LOCATION = "classpath:db/migration";
    private static final String BASELINE_VERSION = "5";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private RolePermissionRepository rolePermissionRepository;

    @Autowired
    private RbacService rbacService;

    @Test
    void migrationCreatesPlatformAdminRoleWithServiceStatusPermission() {
        applyMigration();

        RoleEntity role = roleRepository.findByCode("PLATFORM_ADMIN")
                .orElseThrow(() -> new AssertionError("缺少 PLATFORM_ADMIN 角色"));
        PermissionEntity permission = permissionRepository.findByCode("PLATFORM.SYSTEM.READ")
                .orElseThrow(() -> new AssertionError("缺少 PLATFORM.SYSTEM.READ 权限"));

        List<RolePermissionEntity> links = rolePermissionRepository.findByRoleId(role.getId());
        assertEquals(1, links.size(), "角色权限关联应只有一条");
        assertEquals(permission.getId(), links.get(0).getPermissionId());

        Set<String> permissions = rbacService.permissionsOfRoles(List.of("PLATFORM_ADMIN"));
        assertTrue(permissions.contains("PLATFORM.SYSTEM.READ"),
                "PLATFORM_ADMIN 必须持有平台状态查看权限，实际 " + permissions);
    }

    @Test
    void migrationDoesNotDuplicateRowsWhenReapplied() throws Exception {
        applyMigration();
        forgetVersion("6");
        forgetVersion("7");
        forgetVersion("8");
        MigrateResult result = applyMigration();

        assertEquals(3, result.getSuccessfulMigrations().size(),
                "应只应用平台管理员、邮箱验证与 RBAC 自举迁移");
        List<RoleEntity> roles = roleRepository.findByCodeIn(List.of("PLATFORM_ADMIN"));
        assertEquals(1, roles.size(), "重复应用不得产生重复角色");
        List<PermissionEntity> permissions = permissionRepository.findByCodeIn(
                List.of("PLATFORM.SYSTEM.READ"));
        assertEquals(1, permissions.size(), "重复应用不得产生重复权限");
        assertEquals(1, rolePermissionRepository.findByRoleId(roles.get(0).getId()).size(),
                "重复应用不得产生重复角色权限关联");
    }

    private MigrateResult applyMigration() {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(MIGRATION_LOCATION)
                .baselineOnMigrate(true)
                .baselineVersion(BASELINE_VERSION)
                .load()
                .migrate();
    }

    /**
     * 清掉迁移历史后重跑，用于验证迁移语句本身可重复执行。
     */
    private void forgetVersion(String version) throws Exception {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM \"flyway_schema_history\" WHERE \"version\" = ?")) {
            statement.setString(1, version);
            statement.executeUpdate();
        }
    }
}