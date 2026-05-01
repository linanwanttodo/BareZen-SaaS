package com.barezen.saas.identity.rbac;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 角色权限关联仓储。
 */
public interface RolePermissionRepository extends JpaRepository<RolePermissionEntity, UUID> {

    List<RolePermissionEntity> findByRoleId(UUID roleId);

    void deleteByRoleId(UUID roleId);
}
