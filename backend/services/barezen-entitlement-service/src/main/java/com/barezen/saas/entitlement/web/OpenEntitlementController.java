package com.barezen.saas.entitlement.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.entitlement.service.EntitlementService;
import com.barezen.saas.common.web.security.PermittedInternal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：客户权益查询。
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/open/entitlements")
public class OpenEntitlementController {

    private final EntitlementService entitlementService;

    public OpenEntitlementController(EntitlementService entitlementService) {
        this.entitlementService = entitlementService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<EntitlementView>>> list(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return paged(entitlementService.listEntitlementsForTenant(
                parseUuid(customerId), parseUuid(tenantId)), page, size);
    }

    private static <T> ResponseEntity<ApiResponse<List<T>>> paged(List<T> all, int page,
                                                                  int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        int safePage = Math.max(page, 0);
        int from = Math.min(safePage * safeSize, all.size());
        int to = Math.min(from + safeSize, all.size());
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(all.size()))
                .header("X-Page", String.valueOf(safePage))
                .header("X-Page-Size", String.valueOf(safeSize))
                .body(ApiResponse.ok(all.subList(from, to)));
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "标识格式不正确"));
        }
    }
}
