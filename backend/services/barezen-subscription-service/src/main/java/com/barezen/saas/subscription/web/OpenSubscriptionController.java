package com.barezen.saas.subscription.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.subscription.service.SubscriptionService;
import com.barezen.saas.common.web.security.PermittedInternal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：客户与订阅查询。
 *
 * <p>租户由网关根据 API Key 写入请求头，接口不信任客户端传入的租户标识。</p>
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/open")
public class OpenSubscriptionController {

    private final SubscriptionService subscriptionService;

    public OpenSubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    /**
     * 在当前 API Key 所属租户下创建客户。
     */
    @PostMapping("/customers")
    public ApiResponse<CustomerView> createCustomer(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @Valid @RequestBody OpenCreateCustomerRequest request) {
        return ApiResponse.ok(subscriptionService.createCustomerForTenant(
                parseUuid(tenantId, "tenantId"), request.email(), request.name(),
                request.externalRef()));
    }

    @GetMapping("/customers")
    public ApiResponse<CustomerView> findCustomer(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String email) {
        return ApiResponse.ok(subscriptionService.findCustomerByEmail(
                parseUuid(tenantId, "tenantId"), email));
    }

    @GetMapping("/customers/{id}")
    public ApiResponse<CustomerView> findCustomerById(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @org.springframework.web.bind.annotation.PathVariable String id) {
        CustomerView customer = subscriptionService.findCustomerById(parseUuid(id, "customerId"));
        if (!customer.tenantId().equals(parseUuid(tenantId, "tenantId"))) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "客户不存在", Map.of("customerId", "客户不存在"));
        }
        return ApiResponse.ok(customer);
    }

    @GetMapping("/subscriptions")
    public ResponseEntity<ApiResponse<List<SubscriptionView>>> listSubscriptions(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID customer = parseUuid(customerId, "customerId");
        CustomerView view = subscriptionService.findCustomerById(customer);
        if (!view.tenantId().equals(parseUuid(tenantId, "tenantId"))) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "客户不存在", Map.of("customerId", "客户不存在"));
        }
        List<SubscriptionView> all = subscriptionService.listSubscriptionsByCustomer(customer);
        return paged(all, page, size);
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

    private static UUID parseUuid(String raw, String field) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, "标识格式不正确"));
        }
    }
}
