package com.barezen.saas.notification.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.notification.service.NotificationService;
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
 * 内部通知接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户只按 ID 引用。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/notifications")
public class InternalNotificationController {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final NotificationService notificationService;

    public InternalNotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @PostMapping("/templates")
    @RequiresPermission("NOTIFICATION.WRITE")
    public ApiResponse<TemplateView> createTemplate(
            @RequestBody(required = false) CreateTemplateRequest request) {
        return ApiResponse.ok(notificationService.createTemplate(request));
    }

    @GetMapping("/templates")
    @RequiresPermission("NOTIFICATION.READ")
    public org.springframework.http.ResponseEntity<ApiResponse<List<TemplateView>>> listTemplates(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<TemplateView> result =
                notificationService.listTemplates(page, size);
        return org.springframework.http.ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/templates/{code}")
    @RequiresPermission("NOTIFICATION.READ")
    public ApiResponse<TemplateView> findTemplate(@PathVariable String code) {
        return ApiResponse.ok(notificationService.findTemplate(code));
    }

    @PostMapping("/messages")
    @RequiresPermission("NOTIFICATION.WRITE")
    public ApiResponse<MessageView> createMessage(
            @RequestBody(required = false) CreateMessageRequest request) {
        return ApiResponse.ok(notificationService.createMessage(request));
    }

    @GetMapping("/messages")
    @RequiresPermission("NOTIFICATION.READ")
    public org.springframework.http.ResponseEntity<ApiResponse<List<MessageView>>> listMessages(
            @RequestParam(required = false) String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.data.domain.Page<MessageView> result =
                notificationService.listMessages(parseUuid(tenantId, "tenantId", "租户 ID"),
                        page, size);
        return org.springframework.http.ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

    @GetMapping("/messages/{id}")
    @RequiresPermission("NOTIFICATION.READ")
    public ApiResponse<MessageView> findMessage(@PathVariable String id) {
        return ApiResponse.ok(notificationService.findMessage(
                parseUuid(id, "messageId", "消息 ID")));
    }

    @PostMapping("/messages/{id}/send")
    @RequiresPermission("NOTIFICATION.WRITE")
    public ApiResponse<MessageView> sendMessage(@PathVariable String id) {
        return ApiResponse.ok(notificationService.sendMessage(
                parseUuid(id, "messageId", "消息 ID")));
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