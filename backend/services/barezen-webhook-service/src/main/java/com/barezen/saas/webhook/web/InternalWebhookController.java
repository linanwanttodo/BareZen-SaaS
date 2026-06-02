package com.barezen.saas.webhook.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.webhook.service.DeliveryRegistration;
import com.barezen.saas.webhook.service.WebhookService;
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
 * 内部 Webhook 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户与端点只按 ID 引用，
 * secret 只在注册时接收，查询视图只返回掩码。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/webhooks")
public class InternalWebhookController {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final WebhookService webhookService;

    public InternalWebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/endpoints")
    @RequiresPermission("WEBHOOK.WRITE")
    public ApiResponse<EndpointView> createEndpoint(
            @RequestBody(required = false) CreateEndpointRequest request) {
        return ApiResponse.ok(webhookService.createEndpoint(request));
    }

    @GetMapping("/endpoints")
    @RequiresPermission("WEBHOOK.READ")
    public ApiResponse<List<EndpointView>> listEndpoints(
            @RequestParam(required = false) String tenantId) {
        return ApiResponse.ok(webhookService.listEndpoints(
                parseUuid(tenantId, "tenantId", "租户 ID")));
    }

    @PostMapping("/endpoints/{id}/rotate-secret")
    @RequiresPermission("WEBHOOK.WRITE")
    public ApiResponse<RotatedSecretView> rotateSecret(
            @PathVariable String id,
            @RequestBody(required = false) RotateSecretRequest request) {
        return ApiResponse.ok(webhookService.rotateSecret(
                parseUuid(id, "endpointId", "端点 ID"), request));
    }

    @PostMapping("/endpoints/{id}/disable")
    @RequiresPermission("WEBHOOK.WRITE")
    public ApiResponse<EndpointView> disableEndpoint(@PathVariable String id) {
        return ApiResponse.ok(webhookService.disableEndpoint(
                parseUuid(id, "endpointId", "端点 ID")));
    }

    @PostMapping("/deliveries")
    @RequiresPermission("WEBHOOK.WRITE")
    public ApiResponse<DeliveryView> createDelivery(
            @RequestBody(required = false) CreateDeliveryRequest request) {
        DeliveryRegistration registration = webhookService.registerDelivery(request);
        if (registration.created()) {
            webhookService.attemptDelivery(registration.delivery().id());
        }
        return ApiResponse.ok(webhookService.findDelivery(registration.delivery().id()));
    }

    @GetMapping("/deliveries")
    @RequiresPermission("WEBHOOK.READ")
    public org.springframework.http.ResponseEntity<ApiResponse<List<DeliveryView>>>
            listDeliveries(@RequestParam(required = false) String endpointId,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<DeliveryView> result = webhookService
                .listDeliveries(parseUuid(endpointId, "endpointId", "端点 ID"), page, size);
        return org.springframework.http.ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/deliveries/{id}")
    @RequiresPermission("WEBHOOK.READ")
    public ApiResponse<DeliveryView> findDelivery(@PathVariable String id) {
        return ApiResponse.ok(webhookService.findDelivery(
                parseUuid(id, "deliveryId", "投递记录 ID")));
    }

    @GetMapping("/deliveries/{id}/attempts")
    @RequiresPermission("WEBHOOK.READ")
    public ApiResponse<List<DeliveryAttemptView>> listAttempts(@PathVariable String id) {
        return ApiResponse.ok(webhookService.listAttempts(
                parseUuid(id, "deliveryId", "投递 ID")));
    }

    @PostMapping("/deliveries/{id}/retry")
    @RequiresPermission("WEBHOOK.WRITE")
    public ApiResponse<DeliveryView> retryDelivery(@PathVariable String id) {
        return ApiResponse.ok(webhookService.retryDelivery(
                parseUuid(id, "deliveryId", "投递记录 ID")));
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
        throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}