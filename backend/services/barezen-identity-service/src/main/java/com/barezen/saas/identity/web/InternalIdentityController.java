package com.barezen.saas.identity.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.identity.rbac.CreatePermissionRequest;
import com.barezen.saas.identity.rbac.LoginRecordEntity;
import com.barezen.saas.identity.rbac.PermissionView;
import com.barezen.saas.identity.rbac.RbacService;
import com.barezen.saas.identity.rbac.RolePermissionView;
import com.barezen.saas.identity.user.UserService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Identity 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。开发环境可通过 {@code db/seed} 中的演示账号
 * 进行联调，该账号不属于生产数据。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/identity")
public class InternalIdentityController {

    private final UserService userService;
    private final RbacService rbacService;

    public InternalIdentityController(UserService userService, RbacService rbacService) {
        this.userService = userService;
        this.rbacService = rbacService;
    }

    @PostMapping("/users")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public ApiResponse<UserView> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.ok(userService.createUser(request));
    }

    @GetMapping("/users/{id}")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public ApiResponse<UserView> findById(@PathVariable String id) {
        return ApiResponse.ok(userService.findById(parseUserId(id)));
    }

    @GetMapping("/users")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public ApiResponse<UserView> findByEmail(@RequestParam(required = false) String email) {
        if (email == null || email.isBlank()) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("email", "邮箱不能为空"));
        }
        return ApiResponse.ok(userService.findByEmail(email));
    }

    @GetMapping("/users/all")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public org.springframework.http.ResponseEntity<ApiResponse<List<UserView>>> listUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<UserView> result = userService.listUsers(page, size);
        return org.springframework.http.ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/roles")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<List<RoleView>> listRoles() {
        return ApiResponse.ok(userService.listRoles());
    }

    @PostMapping("/roles")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<RoleView> createRole(@Valid @RequestBody CreateRoleRequest request) {
        return ApiResponse.ok(userService.createRole(request));
    }

    @PostMapping("/users/{id}/roles")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public ApiResponse<UserView> assignRoles(@PathVariable String id,
                                             @Valid @RequestBody AssignRolesRequest request) {
        return ApiResponse.ok(userService.assignRoles(parseUserId(id), request.roles()));
    }

    @GetMapping("/users/{id}/login-records")
    @RequiresPermission("IDENTITY.USER.WRITE")
    public ApiResponse<List<LoginRecordEntity>> loginRecords(@PathVariable String id) {
        return ApiResponse.ok(userService.recentLoginRecords(parseUserId(id)));
    }

    @PostMapping("/permissions")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<PermissionView> createPermission(
            @Valid @RequestBody CreatePermissionRequest request) {
        return ApiResponse.ok(rbacService.createPermission(request));
    }

    @GetMapping("/permissions")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<List<PermissionView>> listPermissions() {
        return ApiResponse.ok(rbacService.listPermissions());
    }

    @GetMapping("/roles/{code}/permissions")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<RolePermissionView> rolePermissions(@PathVariable String code) {
        return ApiResponse.ok(rbacService.findRolePermissions(code));
    }

    @PostMapping("/roles/{code}/permissions")
    @RequiresPermission("IDENTITY.RBAC.WRITE")
    public ApiResponse<RolePermissionView> assignPermissions(
            @PathVariable String code,
            @RequestBody AssignPermissionsRequest request) {
        return ApiResponse.ok(rbacService.assignPermissions(code,
                request == null ? List.of() : request.permissions()));
    }

    /**
     * 角色权限分配请求。
     */
    public record AssignPermissionsRequest(List<String> permissions) {
    }

    private static UUID parseUserId(String rawId) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "用户 ID 格式不正确"));
        }
    }
}
