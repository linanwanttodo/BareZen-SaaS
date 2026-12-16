package com.barezen.saas.payment.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.web.security.PermittedInternal;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.payment.provider.AlipayProvider;
import com.barezen.saas.payment.provider.StripeProvider;
import com.barezen.saas.payment.provider.WechatProvider;
import com.barezen.saas.payment.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Payment 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户、客户与订阅只按 ID 引用，
 * 支付意图与退款存放在本服务的独立数据库。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/payments")
public class InternalPaymentController {

    private final PaymentService paymentService;
    private final org.springframework.beans.factory.ObjectProvider<
            com.barezen.saas.common.web.security.ResourceTenantGuard> tenantGuard;
    private final com.barezen.saas.payment.service.RefundRetryService refundRetryService;
    private final AlipayProvider alipayProvider;
    private final WechatProvider wechatProvider;
    private final StripeProvider stripeProvider;

    public InternalPaymentController(PaymentService paymentService,
                                     com.barezen.saas.payment.service.RefundRetryService
                                             refundRetryService,
                                     AlipayProvider alipayProvider,
                                     WechatProvider wechatProvider,
                                     StripeProvider stripeProvider,
                                     org.springframework.beans.factory.ObjectProvider<
                                             com.barezen.saas.common.web.security.ResourceTenantGuard>
                                             tenantGuard) {
        this.paymentService = paymentService;
        this.tenantGuard = tenantGuard;
        this.refundRetryService = refundRetryService;
        this.alipayProvider = alipayProvider;
        this.wechatProvider = wechatProvider;
        this.stripeProvider = stripeProvider;
    }

    @GetMapping("/tenants/{tenantId}/stats")
    @RequiresPermission("PAYMENT.READ")
    public ApiResponse<java.util.Map<String, Long>> tenantStats(@PathVariable String tenantId) {
        return ApiResponse.ok(paymentService.tenantStats(parseUuid(tenantId, "租户 ID")));
    }

    @GetMapping("/tenants/{tenantId}/trends")
    @RequiresPermission("PAYMENT.READ")
    public ApiResponse<List<PaymentTrendPoint>> tenantTrends(
            @PathVariable String tenantId,
            @RequestParam(defaultValue = "14") int days) {
        return ApiResponse.ok(paymentService.trends(parseUuid(tenantId, "租户 ID"), days));
    }

    @PostMapping("/intents")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> createIntent(
            @Valid @RequestBody CreatePaymentIntentRequest request) {
        return ApiResponse.ok(paymentService.createIntent(request));
    }

    @PostMapping("/intents/{id}/subscription")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<com.barezen.saas.payment.web.PaymentIntentView> linkSubscription(
            @PathVariable String id,
            @jakarta.validation.Valid @RequestBody LinkSubscriptionRequest request) {
        return ApiResponse.ok(paymentService.linkSubscription(
                parseUuid(id, "支付意图 ID"), request.subscriptionId()));
    }

    @PostMapping("/intents/{id}/renewal-claim")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> claimForRenewal(
            @PathVariable String id,
            @Valid @RequestBody LinkSubscriptionRequest request) {
        return ApiResponse.ok(paymentService.claimForRenewal(
                parseUuid(id, "支付意图 ID"), request.subscriptionId()));
    }

    @GetMapping("/intents/{id}")
    @RequiresPermission("PAYMENT.READ")
    public ApiResponse<PaymentIntentView> findIntentById(@PathVariable String id) {
        PaymentIntentView view = paymentService.findIntentById(parseUuid(id, "支付意图 ID"));
        tenantGuard.ifAvailable(guard -> guard.requireAccess(view.tenantId()));
        return ApiResponse.ok(view);
    }

    @GetMapping(value = "/intents", params = "idempotencyKey")
    @RequiresPermission("PAYMENT.READ")
    public ApiResponse<PaymentIntentView> findIntentByIdempotencyKey(
            @RequestParam String tenantId,
            @RequestParam String idempotencyKey) {
        return ApiResponse.ok(paymentService.findIntentByIdempotencyKey(
                parseUuid(tenantId, "租户 ID"), idempotencyKey));
    }

    @GetMapping(value = "/intents", params = "customerId")
    @RequiresPermission("PAYMENT.READ")
    public ResponseEntity<ApiResponse<List<PaymentIntentView>>> listIntentsByCustomer(
            @RequestParam String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<PaymentIntentView> result =
                paymentService.listIntentsByCustomer(parseUuid(customerId, "客户 ID"), page, size);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @PostMapping("/intents/{id}/initiate")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> initiateIntent(
            @PathVariable String id,
            @RequestBody(required = false) InitiatePaymentRequest request) {
        return ApiResponse.ok(paymentService.initiateIntent(
                parseUuid(id, "paymentIntentId"), request));
    }

    @PostMapping("/intents/{id}/sync")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> syncIntent(@PathVariable String id) {
        return ApiResponse.ok(paymentService.syncIntent(parseUuid(id, "paymentIntentId")));
    }

    @PostMapping("/intents/{id}/confirm")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> confirmIntent(
            @PathVariable String id,
            @RequestBody(required = false) ConfirmPaymentIntentRequest request) {
        return ApiResponse.ok(paymentService.confirmIntent(
                parseUuid(id, "支付意图 ID"), request));
    }

    @PostMapping("/intents/{id}/cancel")
    @RequiresPermission("PAYMENT.WRITE")
    public ApiResponse<PaymentIntentView> cancelIntent(@PathVariable String id) {
        return ApiResponse.ok(paymentService.cancelIntent(parseUuid(id, "支付意图 ID")));
    }

    @PostMapping("/intents/{id}/refunds")
    @RequiresPermission("PAYMENT.REFUND")
    public ApiResponse<RefundView> createRefund(
            @PathVariable String id,
            @Valid @RequestBody CreateRefundRequest request) {
        return ApiResponse.ok(paymentService.createRefund(
                parseUuid(id, "支付意图 ID"), request));
    }

    @PermittedInternal
    @PostMapping(value = "/callbacks/alipay",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> alipayCallback(
            @RequestParam java.util.Map<String, String> params) {
        java.util.Optional<com.barezen.saas.payment.provider.PaymentNotification> notification =
                alipayProvider.verifyNotify(params);
        if (notification.isEmpty()) {
            return ResponseEntity.badRequest().body("failure");
        }
        paymentService.confirmByCallback("alipay", notification.get());
        return ResponseEntity.ok("success");
    }

    @PermittedInternal
    @PostMapping(value = "/callbacks/wechat",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<java.util.Map<String, String>> wechatCallback(
            @RequestHeader java.util.Map<String, String> headers,
            @RequestBody(required = false) String body) {
        java.util.Optional<com.barezen.saas.payment.provider.PaymentNotification> notification =
                wechatProvider.parseNotify(headers, body);
        if (notification.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(java.util.Map.of("code", "FAIL", "message", "验签失败"));
        }
        paymentService.confirmByCallback("wechat", notification.get());
        return ResponseEntity.ok(java.util.Map.of("code", "SUCCESS", "message", "成功"));
    }

    @PermittedInternal
    @PostMapping(value = "/callbacks/stripe",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> stripeCallback(
            @RequestHeader java.util.Map<String, String> headers,
            @RequestBody(required = false) String body) {
        java.util.Optional<com.barezen.saas.payment.provider.PaymentNotification> notification =
                stripeProvider.parseWebhook(headers, body);
        if (notification.isEmpty()) {
            return ResponseEntity.badRequest().body("invalid signature");
        }
        paymentService.confirmByCallback("stripe", notification.get());
        return ResponseEntity.ok("ok");
    }

    @PostMapping("/refunds/{id}/retry")
    @RequiresPermission("PAYMENT.REFUND")
    public ApiResponse<RefundView> retryRefund(@PathVariable String id) {
        return ApiResponse.ok(refundRetryService.retry(parseUuid(id, "refundId")));
    }

    @GetMapping("/refunds/{id}")
    @RequiresPermission("PAYMENT.READ")
    public ApiResponse<RefundView> findRefundById(@PathVariable String id) {
        return ApiResponse.ok(paymentService.findRefundById(parseUuid(id, "退款 ID")));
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