package com.barezen.saas.subscription.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.PermittedInternal;
import com.barezen.saas.subscription.service.SubscriptionService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：结账会话创建。
 *
 * <p>租户由网关根据 API Key 写入请求头，接口不信任客户端传入的租户标识。</p>
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/open/checkout")
public class OpenCheckoutController {

    private final SubscriptionService subscriptionService;

    public OpenCheckoutController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    /**
     * 在当前 API Key 所属租户下创建结账会话。
     */
    @PostMapping("/sessions")
    public ApiResponse<CheckoutSessionView> createSession(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @Valid @RequestBody OpenCreateCheckoutSessionRequest request) {
        return ApiResponse.ok(subscriptionService.createCheckoutSessionForTenant(
                parseUuid(tenantId, "tenantId"), request.customerId(), request.planId(),
                request.priceId(), request.successUrl(), request.cancelUrl()));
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