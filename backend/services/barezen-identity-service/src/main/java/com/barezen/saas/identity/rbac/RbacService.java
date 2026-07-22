package com.barezen.saas.identity.rbac;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 权限点与角色权限业务。
 *
 * <p>权限点编码全大写点分；角色权限整体替换；权限编码集合是角色对外声明的授权范围。</p>
 */
@Service
public class RbacService {

    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final com.barezen.saas.identity.user.RoleRepository roleRepository;

    public RbacService(PermissionRepository permissionRepository,
                       RolePermissionRepository rolePermissionRepository,
                       com.barezen.saas.identity.user.RoleRepository roleRepository) {
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.roleRepository = roleRepository;
    }

    /**
     * 创建权限点。编码统一大写，重复编码返回冲突。
     */
    @Transactional
    public PermissionView createPermission(CreatePermissionRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String code = normalizeCode(request.code());
        String name = request.name() == null ? "" : request.name().trim();
        if (code.isEmpty() || name.isEmpty()) {
            throw invalid("code", "权限编码与名称不能为空");
        }
        if (permissionRepository.findByCode(code).isPresent()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "权限编码已存在", Map.of("code", "权限编码已存在"));
        }
        PermissionEntity permission = new PermissionEntity();
        permission.setId(UUID.randomUUID());
        permission.setCode(code);
        permission.setName(name);
        permission.setCreatedAt(Instant.now());
        try {
            permissionRepository.save(permission);
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "权限编码已存在", Map.of("code", "权限编码已存在"));
        }
        return toView(permission);
    }

    /**
     * 列出全部权限点。
     */
    @Transactional(readOnly = true)
    public List<PermissionView> listPermissions() {
        return permissionRepository.findAll().stream()
                .sorted(java.util.Comparator.comparing(PermissionEntity::getCode))
                .map(RbacService::toView)
                .toList();
    }

    /**
     * 替换角色的权限集合。角色与权限编码都必须存在。
     */
    @Transactional
    public RolePermissionView assignPermissions(String roleCode,
                                                List<String> permissionCodes) {
        var role = roleRepository.findByCode(requireRoleCode(roleCode))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "角色不存在", Map.of("role", "角色不存在")));
        Set<String> requested = new LinkedHashSet<>();
        if (permissionCodes != null) {
            permissionCodes.forEach(code -> requested.add(normalizeCode(code)));
        }
        requested.remove("");
        List<PermissionEntity> permissions = requested.isEmpty()
                ? List.of() : permissionRepository.findByCodeIn(List.copyOf(requested));
        if (permissions.size() != requested.size()) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("permissions", "存在未定义的权限编码"));
        }

        // 先落删除再插入：重叠集合下否则唯一约束 (role_id, permission_id) 冲突
        rolePermissionRepository.deleteByRoleIdAndPermissionIdIn(role.getId(),
                permissions.stream().map(PermissionEntity::getId).toList());
        rolePermissionRepository.deleteByRoleIdAndPermissionIdNotIn(role.getId(),
                permissions.stream().map(PermissionEntity::getId).toList());
        rolePermissionRepository.flush();
        for (PermissionEntity permission : permissions) {
            RolePermissionEntity link = new RolePermissionEntity();
            link.setId(UUID.randomUUID());
            link.setRoleId(role.getId());
            link.setPermissionId(permission.getId());
            rolePermissionRepository.save(link);
        }
        return new RolePermissionView(role.getCode(),
                permissions.stream()
                        .map(PermissionEntity::getCode)
                        .sorted()
                        .toList());
    }

    /**
     * 查询角色的权限编码集合。
     */
    @Transactional(readOnly = true)
    public RolePermissionView findRolePermissions(String roleCode) {
        var role = roleRepository.findByCode(requireRoleCode(roleCode))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "角色不存在", Map.of("role", "角色不存在")));
        List<String> codes = rolePermissionRepository.findByRoleId(role.getId()).stream()
                .map(link -> permissionRepository.findById(link.getPermissionId()))
                .flatMap(java.util.Optional::stream)
                .map(PermissionEntity::getCode)
                .sorted()
                .toList();
        return new RolePermissionView(role.getCode(), codes);
    }

    /**
     * 汇总一组角色的全部权限编码。
     */
    @Transactional(readOnly = true)
    public Set<String> permissionsOfRoles(List<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Set.of();
        }
        Set<String> codes = new LinkedHashSet<>();
        for (String roleCode : roleCodes) {
            roleRepository.findByCode(roleCode).ifPresent(role ->
                    rolePermissionRepository.findByRoleId(role.getId()).forEach(link ->
                            permissionRepository.findById(link.getPermissionId())
                                    .ifPresent(permission -> codes.add(permission.getCode()))));
        }
        return Set.copyOf(codes);
    }

    private static String requireRoleCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            throw invalid("role", "角色编码不能为空");
        }
        return roleCode.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private static PermissionView toView(PermissionEntity permission) {
        return new PermissionView(permission.getId(), permission.getCode(),
                permission.getName());
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                "请求参数不合法", Map.of(field, hint));
    }
}
