package com.barezen.saas.entitlement.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.web.security.ResourceTenantGuard;
import com.barezen.saas.entitlement.service.EntitlementService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部权益接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户、客户与套餐只按 ID 引用，
 * 功能项、套餐绑定与客户权益存放在本服务的独立数据库。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/entitlements")
public class InternalEntitlementController {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final EntitlementService entitlementService;
    private final org.springframework.beans.factory.ObjectProvider<ResourceTenantGuard> tenantGuard;

    public InternalEntitlementController(
            EntitlementService entitlementService,
            org.springframework.beans.factory.ObjectProvider<ResourceTenantGuard> tenantGuard) {
        this.entitlementService = entitlementService;
        this.tenantGuard = tenantGuard;
    }

    @PostMapping("/features")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<FeatureView> createFeature(
            @RequestParam String tenantId,
            @RequestBody(required = false) CreateFeatureRequest request) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.createFeature(requiredTenantId, request));
    }

    @GetMapping("/features")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<List<FeatureView>> listFeatures(@RequestParam String tenantId) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.listFeatures(requiredTenantId));
    }

    @GetMapping("/features/{code}")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<FeatureView> findFeature(
            @RequestParam String tenantId,
            @PathVariable String code) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.findFeature(requiredTenantId, code));
    }

    @PostMapping("/plans/{planId}/features")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<PlanFeatureView> bindPlanFeature(
            @RequestParam String tenantId,
            @PathVariable String planId,
            @RequestBody(required = false) CreatePlanFeatureRequest request) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.bindPlanFeature(
                requiredTenantId, parseUuid(planId, "planId", "套餐 ID"), request));
    }

    @GetMapping("/plans/{planId}/features")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<List<PlanFeatureView>> listPlanFeatures(
            @RequestParam String tenantId,
            @PathVariable String planId) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.listPlanFeatures(requiredTenantId,
                parseUuid(planId, "planId", "套餐 ID")));
    }

    @PostMapping("/entitlements/grant")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<EntitlementView> grant(
            @RequestParam String tenantId,
            @RequestBody(required = false) GrantEntitlementRequest request) {
        UUID pathTenant = parseUuid(tenantId, "tenantId", "租户 ID");
        if (request == null || request.tenantId() == null
                || !pathTenant.equals(request.tenantId())) {
            // 租户必须同时出现在查询参数与请求体且保持一致：
            // 拦截器只能看到查询参数，仅凭 JSON 体传租户会被绕过
            throw new com.barezen.saas.common.core.error.BareZenException(
                    com.barezen.saas.common.core.error.CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法",
                    java.util.Map.of("tenantId", "查询参数与请求体的租户不一致"));
        }
        requireTenantAccess(pathTenant);
        return ApiResponse.ok(entitlementService.grant(request));
    }

    @GetMapping("/entitlements")
    @RequiresPermission("ENTITLEMENT.READ")
    public ResponseEntity<ApiResponse<List<EntitlementView>>> listEntitlements(
            @RequestParam String tenantId,
            @RequestParam(required = false) String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        Page<EntitlementView> result = entitlementService.listEntitlements(
                requiredTenantId,
                parseUuid(customerId, "customerId", "客户 ID"), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @PostMapping("/entitlements/check")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<EntitlementCheckView> check(
            @RequestParam String tenantId,
            @RequestBody(required = false) CheckEntitlementRequest request) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.check(requiredTenantId, request));
    }

    @PostMapping("/entitlements/consume")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<EntitlementCheckView> consume(
            @RequestParam String tenantId,
            @RequestBody(required = false) ConsumeEntitlementRequest request) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        return ApiResponse.ok(entitlementService.consume(requiredTenantId, request));
    }

    private void requireTenantAccess(UUID tenantId) {
        tenantGuard.ifAvailable(guard -> guard.requireAccess(tenantId));
    }

    private static UUID parseUuid(String rawId, String field, String fieldLabel) {
        if (rawId == null || rawId.isBlank()) {
            throw invalid(field, fieldLabel + "不能为空");
        }
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException exception) {
            throw invalid(field, fieldLabel + "格式不正确");
        }
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}