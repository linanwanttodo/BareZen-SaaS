package com.barezen.saas.subscription.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.subscription.service.SubscriptionService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Subscription 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户、套餐与价格分布在其他服务的数据库中，
 * 这里只按 ID 引用；客户、结账会话与订阅存放在本服务的独立数据库。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/subscriptions")
public class InternalSubscriptionController {

    private final SubscriptionService subscriptionService;
    private final com.barezen.saas.subscription.service.CheckoutService checkoutService;
    private final org.springframework.beans.factory.ObjectProvider<
            com.barezen.saas.common.web.security.ResourceTenantGuard> tenantGuard;

    public InternalSubscriptionController(
            SubscriptionService subscriptionService,
            com.barezen.saas.subscription.service.CheckoutService checkoutService,
            org.springframework.beans.factory.ObjectProvider<
                    com.barezen.saas.common.web.security.ResourceTenantGuard> tenantGuard) {
        this.subscriptionService = subscriptionService;
        this.checkoutService = checkoutService;
        this.tenantGuard = tenantGuard;
    }

    @GetMapping("/tenants/{tenantId}/stats")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ApiResponse<java.util.Map<String, Long>> tenantStats(@PathVariable String tenantId) {
        return ApiResponse.ok(subscriptionService.tenantStats(parseUuid(tenantId, "租户 ID")));
    }

    @PostMapping("/customers")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<CustomerView> createCustomer(
            @Valid @RequestBody CreateCustomerRequest request) {
        return ApiResponse.ok(subscriptionService.createCustomer(request));
    }

    @GetMapping("/customers/{id}")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ApiResponse<CustomerView> findCustomerById(@PathVariable String id) {
        CustomerView view = subscriptionService.findCustomerById(parseUuid(id, "客户 ID"));
        tenantGuard.ifAvailable(guard -> guard.requireAccess(view.tenantId()));
        return ApiResponse.ok(view);
    }

    @GetMapping("/tenants/{tenantId}/customers")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ResponseEntity<ApiResponse<List<CustomerView>>> listCustomers(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<CustomerView> result = subscriptionService.listCustomers(
                parseUuid(tenantId, "租户 ID"), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @PutMapping("/customers/{id}")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<CustomerView> updateCustomer(
            @PathVariable String id,
            @Valid @RequestBody UpdateCustomerRequest request) {
        return ApiResponse.ok(subscriptionService.updateCustomer(
                parseUuid(id, "客户 ID"), request));
    }

    @GetMapping(value = "/customers", params = {"email", "tenantId"})
    @RequiresPermission("SUBSCRIPTION.READ")
    public ApiResponse<CustomerView> findCustomerByEmail(@RequestParam String email,
                                                         @RequestParam String tenantId) {
        return ApiResponse.ok(subscriptionService.findCustomerByEmail(
                parseUuid(tenantId, "租户 ID"), email));
    }

    @PostMapping("/checkout-sessions")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<CheckoutSessionView> createCheckoutSession(
            @Valid @RequestBody CreateCheckoutSessionRequest request) {
        return ApiResponse.ok(subscriptionService.createCheckoutSession(request));
    }

    @GetMapping("/checkout-sessions/{id}")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ApiResponse<CheckoutSessionView> findCheckoutSessionById(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.findCheckoutSessionById(
                parseUuid(id, "结账会话 ID")));
    }

    @PostMapping("/checkout-sessions/{id}/complete")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> completeCheckoutSession(
            @PathVariable String id,
            @Valid @RequestBody CompleteCheckoutSessionRequest request) {
        return ApiResponse.ok(checkoutService.completeCheckoutSession(
                parseUuid(id, "结账会话 ID"), request));
    }

    @GetMapping("/subscriptions/{id}")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ApiResponse<SubscriptionView> findSubscriptionById(@PathVariable String id) {
        SubscriptionView view = subscriptionService.findSubscriptionById(
                parseUuid(id, "订阅 ID"));
        tenantGuard.ifAvailable(guard -> guard.requireAccess(view.tenantId()));
        return ApiResponse.ok(view);
    }

    @GetMapping("/subscriptions")
    @RequiresPermission("SUBSCRIPTION.READ")
    public ResponseEntity<ApiResponse<List<SubscriptionView>>> listSubscriptionsByCustomer(
            @RequestParam String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SubscriptionView> result = subscriptionService.listSubscriptionsByCustomer(
                parseUuid(customerId, "客户 ID"), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @PostMapping("/subscriptions/{id}/cancel")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> cancelSubscription(
            @PathVariable String id,
            @Valid @RequestBody CancelSubscriptionRequest request) {
        return ApiResponse.ok(subscriptionService.cancelSubscription(
                parseUuid(id, "订阅 ID"), request));
    }

    @PostMapping("/subscriptions/{id}/renew")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> renewSubscription(
            @PathVariable String id,
            @RequestBody(required = false) RenewSubscriptionRequest request) {
        return ApiResponse.ok(checkoutService.renewSubscription(
                parseUuid(id, "subscriptionId"), request));
    }

    @PostMapping("/subscriptions/{id}/resume")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> resumeSubscription(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.resumeSubscription(
                parseUuid(id, "订阅 ID")));
    }

    @PostMapping("/subscriptions/{id}/pause")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> pauseSubscription(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.pauseSubscription(
                parseUuid(id, "订阅 ID")));
    }

    @PostMapping("/subscriptions/{id}/resume-pause")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> resumePausedSubscription(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.resumePausedSubscription(
                parseUuid(id, "订阅 ID")));
    }

    @PostMapping("/subscriptions/{id}/process-due")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> processDue(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.processDueSubscription(
                parseUuid(id, "订阅 ID")));
    }

    @PostMapping("/subscriptions/{id}/expire")
    @RequiresPermission("SUBSCRIPTION.WRITE")
    public ApiResponse<SubscriptionView> expire(@PathVariable String id) {
        return ApiResponse.ok(subscriptionService.expireSubscription(
                parseUuid(id, "订阅 ID")));
    }

    private static UUID parseUuid(String rawId, String fieldLabel) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", fieldLabel + "格式不正确"));
        }
    }
}
