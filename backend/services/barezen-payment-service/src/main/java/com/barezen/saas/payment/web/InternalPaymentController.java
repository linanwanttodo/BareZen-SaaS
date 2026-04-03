package com.barezen.saas.payment.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.payment.service.PaymentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    public InternalPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/intents")
    public ApiResponse<PaymentIntentView> createIntent(
            @Valid @RequestBody CreatePaymentIntentRequest request) {
        return ApiResponse.ok(paymentService.createIntent(request));
    }

    @GetMapping("/intents/{id}")
    public ApiResponse<PaymentIntentView> findIntentById(@PathVariable String id) {
        return ApiResponse.ok(paymentService.findIntentById(parseUuid(id, "支付意图 ID")));
    }

    @GetMapping(value = "/intents", params = "idempotencyKey")
    public ApiResponse<PaymentIntentView> findIntentByIdempotencyKey(
            @RequestParam String idempotencyKey) {
        return ApiResponse.ok(paymentService.findIntentByIdempotencyKey(idempotencyKey));
    }

    @GetMapping(value = "/intents", params = "customerId")
    public ApiResponse<List<PaymentIntentView>> listIntentsByCustomer(
            @RequestParam String customerId) {
        return ApiResponse.ok(paymentService.listIntentsByCustomer(
                parseUuid(customerId, "客户 ID")));
    }

    @PostMapping("/intents/{id}/initiate")
    public ApiResponse<PaymentIntentView> initiateIntent(
            @PathVariable String id,
            @RequestBody(required = false) InitiatePaymentRequest request) {
        return ApiResponse.ok(paymentService.initiateIntent(
                parseUuid(id, "paymentIntentId"), request));
    }

    @PostMapping("/intents/{id}/sync")
    public ApiResponse<PaymentIntentView> syncIntent(@PathVariable String id) {
        return ApiResponse.ok(paymentService.syncIntent(parseUuid(id, "paymentIntentId")));
    }

    @PostMapping("/intents/{id}/confirm")
    public ApiResponse<PaymentIntentView> confirmIntent(
            @PathVariable String id,
            @RequestBody(required = false) ConfirmPaymentIntentRequest request) {
        return ApiResponse.ok(paymentService.confirmIntent(
                parseUuid(id, "支付意图 ID"), request));
    }

    @PostMapping("/intents/{id}/refunds")
    public ApiResponse<RefundView> createRefund(
            @PathVariable String id,
            @Valid @RequestBody CreateRefundRequest request) {
        return ApiResponse.ok(paymentService.createRefund(
                parseUuid(id, "支付意图 ID"), request));
    }

    @GetMapping("/refunds/{id}")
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