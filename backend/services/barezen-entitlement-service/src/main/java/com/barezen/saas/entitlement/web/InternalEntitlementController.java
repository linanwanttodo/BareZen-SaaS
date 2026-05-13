package com.barezen.saas.entitlement.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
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

    public InternalEntitlementController(EntitlementService entitlementService) {
        this.entitlementService = entitlementService;
    }

    @PostMapping("/features")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<FeatureView> createFeature(
            @RequestBody(required = false) CreateFeatureRequest request) {
        return ApiResponse.ok(entitlementService.createFeature(request));
    }

    @GetMapping("/features")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<List<FeatureView>> listFeatures() {
        return ApiResponse.ok(entitlementService.listFeatures());
    }

    @GetMapping("/features/{code}")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<FeatureView> findFeature(@PathVariable String code) {
        return ApiResponse.ok(entitlementService.findFeature(code));
    }

    @PostMapping("/plans/{planId}/features")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<PlanFeatureView> bindPlanFeature(
            @PathVariable String planId,
            @RequestBody(required = false) CreatePlanFeatureRequest request) {
        return ApiResponse.ok(entitlementService.bindPlanFeature(
                parseUuid(planId, "planId", "套餐 ID"), request));
    }

    @GetMapping("/plans/{planId}/features")
    @RequiresPermission("ENTITLEMENT.READ")
    public ApiResponse<List<PlanFeatureView>> listPlanFeatures(@PathVariable String planId) {
        return ApiResponse.ok(entitlementService.listPlanFeatures(
                parseUuid(planId, "planId", "套餐 ID")));
    }

    @PostMapping("/entitlements/grant")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<EntitlementView> grant(
            @RequestBody(required = false) GrantEntitlementRequest request) {
        return ApiResponse.ok(entitlementService.grant(request));
    }

    @GetMapping("/entitlements")
    @RequiresPermission("ENTITLEMENT.READ")
    public ResponseEntity<ApiResponse<List<EntitlementView>>> listEntitlements(
            @RequestParam(required = false) String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<EntitlementView> result = entitlementService.listEntitlements(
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
            @RequestBody(required = false) CheckEntitlementRequest request) {
        return ApiResponse.ok(entitlementService.check(request));
    }

    @PostMapping("/entitlements/consume")
    @RequiresPermission("ENTITLEMENT.WRITE")
    public ApiResponse<EntitlementCheckView> consume(
            @RequestBody(required = false) ConsumeEntitlementRequest request) {
        return ApiResponse.ok(entitlementService.consume(request));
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