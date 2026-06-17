package com.barezen.saas.subscription.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.subscription.service.CheckoutService;
import com.barezen.saas.common.web.security.PermittedInternal;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开结账接口。
 *
 * <p>只通过网关的 /platform-api/v1/checkout/** 公开；服务内路径保持 /internal-api，
 * 不直接暴露给外部。</p>
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/checkout")
public class CheckoutController {

    private final CheckoutService checkoutService;

    public CheckoutController(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @GetMapping("/sessions/{sessionId}")
    public ApiResponse<CheckoutSessionPublicView> findSession(@PathVariable String sessionId) {
        return ApiResponse.ok(checkoutService.findSession(parseUuid(sessionId)));
    }

    @PostMapping("/sessions/{sessionId}/pay")
    public ApiResponse<PayCheckoutResponse> pay(
            @PathVariable String sessionId,
            @Valid @RequestBody(required = false) PayCheckoutRequest request) {
        return ApiResponse.ok(checkoutService.pay(parseUuid(sessionId), request));
    }

    private static UUID parseUuid(String rawId) {
        try {
            return UUID.fromString(rawId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "结账会话 ID 格式不正确"));
        }
    }
}