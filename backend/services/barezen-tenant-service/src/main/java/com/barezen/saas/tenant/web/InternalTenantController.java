package com.barezen.saas.tenant.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.PermittedInternal;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.tenant.tenant.TenantRules;
import com.barezen.saas.tenant.tenant.TenantService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Tenant 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户、成员与应用均使用独立数据库，
 * 成员只按值引用 Identity 服务的用户 ID。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/tenants")
public class InternalTenantController {

    private final TenantService tenantService;

    public InternalTenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<TenantView> createTenant(@Valid @RequestBody CreateTenantRequest request) {
        return ApiResponse.ok(tenantService.createTenant(request));
    }

    @GetMapping("/stats")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<Map<String, Long>> stats() {
        return ApiResponse.ok(tenantService.stats());
    }

    @GetMapping("/my")
    @PermittedInternal
    public ApiResponse<List<TenantView>> myTenants(
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String userId) {
        return ApiResponse.ok(tenantService.listTenantsForUser(parseUserId(userId)));
    }

    @GetMapping("/my/{id}/applications")
    @PermittedInternal
    public ResponseEntity<ApiResponse<List<ApplicationView>>> myApplications(
            @PathVariable String id,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ApplicationView> result = tenantService.listApplicationsForUser(
                parseTenantId(id), parseUserId(userId), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/{id}")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<TenantView> findById(@PathVariable String id) {
        return ApiResponse.ok(tenantService.findById(parseTenantId(id)));
    }

    @GetMapping(params = "slug")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<TenantView> findBySlug(@RequestParam String slug) {
        return ApiResponse.ok(tenantService.findBySlug(slug));
    }

    @GetMapping
    @RequiresPermission("TENANT.READ")
    public ResponseEntity<ApiResponse<List<TenantView>>> listTenants(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<TenantView> result = tenantService.listTenants(page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @PostMapping("/{id}/members")
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<MemberView> addMember(
            @PathVariable String id,
            @Valid @RequestBody AddMemberRequest request,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String userId,
            @RequestHeader(value = "X-BareZen-Roles", required = false) String roles) {
        return ApiResponse.ok(tenantService.addMember(parseTenantId(id), request,
                caller(userId, roles)));
    }

    @GetMapping("/{id}/members/{memberId}/membership")
    @PermittedInternal
    public ResponseEntity<Void> membership(@PathVariable String id,
                                           @PathVariable String memberId) {
        boolean member = tenantService.isMember(parseTenantId(id), parseTenantId(memberId));
        return member ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/{id}/members")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<List<MemberView>> listMembers(@PathVariable String id) {
        return ApiResponse.ok(tenantService.listMembers(parseTenantId(id)));
    }

    @PatchMapping("/{id}/members/{memberId}/role")
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<MemberView> changeMemberRole(
            @PathVariable String id,
            @PathVariable String memberId,
            @Valid @RequestBody ChangeMemberRoleRequest request,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String userId,
            @RequestHeader(value = "X-BareZen-Roles", required = false) String roles) {
        return ApiResponse.ok(tenantService.changeMemberRole(parseTenantId(id),
                parseTenantId(memberId), TenantRules.parseRole(request.role()),
                caller(userId, roles)));
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @RequiresPermission("TENANT.WRITE")
    public ResponseEntity<Void> removeMember(
            @PathVariable String id,
            @PathVariable String memberId,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String userId,
            @RequestHeader(value = "X-BareZen-Roles", required = false) String roles) {
        tenantService.removeMember(parseTenantId(id), parseTenantId(memberId),
                caller(userId, roles));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/applications/{applicationId}/rotate-key")
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<ApplicationView> rotateApiKey(
            @PathVariable String id, @PathVariable String applicationId,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String actor) {
        return ApiResponse.ok(tenantService.rotateApiKey(parseTenantId(id),
                parseUuid(applicationId, "applicationId"), actor));
    }

    @PostMapping("/{id}/applications/{applicationId}/disable")
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<ApplicationView> disableApplication(
            @PathVariable String id, @PathVariable String applicationId,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String actor) {
        return ApiResponse.ok(tenantService.disableApplication(parseTenantId(id),
                parseUuid(applicationId, "applicationId"), actor));
    }

    @GetMapping("/applications/verify")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<ApplicationView> verifyApiKey(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey) {
        return ApiResponse.ok(tenantService.verifyApiKey(apiKey)
                .orElseThrow(() -> new com.barezen.saas.common.core.error.BareZenException(
                        com.barezen.saas.common.core.error.CommonErrorCode.UNAUTHORIZED,
                        "API Key 无效或已停用")));
    }

    @PostMapping("/{id}/applications")
    @RequiresPermission("TENANT.WRITE")
    public ApiResponse<ApplicationView> createApplication(
            @PathVariable String id, @Valid @RequestBody CreateApplicationRequest request,
            @RequestHeader(value = "X-BareZen-User-Id", required = false) String actor) {
        return ApiResponse.ok(tenantService.createApplication(parseTenantId(id), request,
                actor));
    }

    @GetMapping("/{id}/applications")
    @RequiresPermission("TENANT.READ")
    public ResponseEntity<ApiResponse<List<ApplicationView>>> listApplications(
            @PathVariable String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<ApplicationView> result = tenantService.listApplications(parseTenantId(id), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/{id}/applications/{applicationId}/audit")
    @RequiresPermission("TENANT.READ")
    public ApiResponse<java.util.List<ApplicationAuditView>> listAudit(
            @PathVariable String id, @PathVariable String applicationId) {
        return ApiResponse.ok(tenantService.listAudit(parseTenantId(id),
                parseUuid(applicationId, "applicationId")));
    }

    private static UUID parseUuid(String rawId, String field) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, "标识格式不正确"));
        }
    }

    private static com.barezen.saas.tenant.tenant.TenantCaller caller(String userId,
                                                                     String roles) {
        return new com.barezen.saas.tenant.tenant.TenantCaller(
                parseUserId(userId), hasPlatformAdminRole(roles));
    }

    private static boolean hasPlatformAdminRole(String roles) {
        if (roles == null || roles.isBlank()) {
            return false;
        }
        for (String role : roles.split(",")) {
            String normalized = role.trim().toUpperCase(java.util.Locale.ROOT);
            if ("ADMIN".equals(normalized) || "PLATFORM_ADMIN".equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    private static UUID parseUserId(String rawId) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.UNAUTHORIZED,
                    "未认证或认证已失效", Map.of("userId", "缺少有效的调用者身份"));
        }
    }

    private static UUID parseTenantId(String rawId) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "租户 ID 格式不正确"));
        }
    }
}