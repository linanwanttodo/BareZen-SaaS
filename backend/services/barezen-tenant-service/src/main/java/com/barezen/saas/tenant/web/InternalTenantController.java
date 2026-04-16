package com.barezen.saas.tenant.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.tenant.tenant.TenantService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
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
    public ApiResponse<TenantView> createTenant(@Valid @RequestBody CreateTenantRequest request) {
        return ApiResponse.ok(tenantService.createTenant(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<TenantView> findById(@PathVariable String id) {
        return ApiResponse.ok(tenantService.findById(parseTenantId(id)));
    }

    @GetMapping(params = "slug")
    public ApiResponse<TenantView> findBySlug(@RequestParam String slug) {
        return ApiResponse.ok(tenantService.findBySlug(slug));
    }

    @GetMapping
    public ApiResponse<List<TenantView>> listTenants() {
        return ApiResponse.ok(tenantService.listTenants());
    }

    @PostMapping("/{id}/members")
    public ApiResponse<MemberView> addMember(@PathVariable String id,
                                             @Valid @RequestBody AddMemberRequest request) {
        return ApiResponse.ok(tenantService.addMember(parseTenantId(id), request));
    }

    @GetMapping("/{id}/members")
    public ApiResponse<List<MemberView>> listMembers(@PathVariable String id) {
        return ApiResponse.ok(tenantService.listMembers(parseTenantId(id)));
    }

    @PostMapping("/{id}/applications/{applicationId}/rotate-key")
    public ApiResponse<ApplicationView> rotateApiKey(@PathVariable String id,
                                                     @PathVariable String applicationId) {
        return ApiResponse.ok(tenantService.rotateApiKey(parseTenantId(id),
                parseUuid(applicationId, "applicationId")));
    }

    @PostMapping("/{id}/applications/{applicationId}/disable")
    public ApiResponse<ApplicationView> disableApplication(@PathVariable String id,
                                                           @PathVariable String applicationId) {
        return ApiResponse.ok(tenantService.disableApplication(parseTenantId(id),
                parseUuid(applicationId, "applicationId")));
    }

    @GetMapping("/applications/verify")
    public ApiResponse<ApplicationView> verifyApiKey(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey) {
        return ApiResponse.ok(tenantService.verifyApiKey(apiKey)
                .orElseThrow(() -> new com.barezen.saas.common.core.error.BareZenException(
                        com.barezen.saas.common.core.error.CommonErrorCode.UNAUTHORIZED,
                        "API Key 无效或已停用")));
    }

    @PostMapping("/{id}/applications")
    public ApiResponse<ApplicationView> createApplication(
            @PathVariable String id, @Valid @RequestBody CreateApplicationRequest request) {
        return ApiResponse.ok(tenantService.createApplication(parseTenantId(id), request));
    }

    @GetMapping("/{id}/applications")
    public ApiResponse<List<ApplicationView>> listApplications(@PathVariable String id) {
        return ApiResponse.ok(tenantService.listApplications(parseTenantId(id)));
    }

    private static UUID parseUuid(String rawId, String field) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, "标识格式不正确"));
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