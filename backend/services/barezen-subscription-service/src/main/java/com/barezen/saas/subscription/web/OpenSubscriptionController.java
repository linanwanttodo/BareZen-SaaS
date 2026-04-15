package com.barezen.saas.subscription.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.subscription.service.SubscriptionService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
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
@RequestMapping("/internal-api/v1/open")
public class OpenSubscriptionController {

    private final SubscriptionService subscriptionService;

    public OpenSubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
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
    public ApiResponse<List<SubscriptionView>> listSubscriptions(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String customerId) {
        UUID customer = parseUuid(customerId, "customerId");
        CustomerView view = subscriptionService.findCustomerById(customer);
        if (!view.tenantId().equals(parseUuid(tenantId, "tenantId"))) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "客户不存在", Map.of("customerId", "客户不存在"));
        }
        return ApiResponse.ok(subscriptionService.listSubscriptionsByCustomer(customer));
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
