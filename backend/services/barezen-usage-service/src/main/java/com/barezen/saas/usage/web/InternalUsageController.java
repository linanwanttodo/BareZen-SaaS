package com.barezen.saas.usage.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.common.web.security.RequiresPermission;
import com.barezen.saas.common.web.security.ResourceTenantGuard;
import com.barezen.saas.usage.service.UsageService;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内部 Usage 接口。
 *
 * <p>只允许内网访问，不进入网关路由表。租户与客户只按 ID 引用，
 * 计量项与用量事件存放在本服务的独立数据库。</p>
 */
@RestController
@RequestMapping("/internal-api/v1/usage")
public class InternalUsageController {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final UsageService usageService;
    private final org.springframework.beans.factory.ObjectProvider<ResourceTenantGuard> tenantGuard;

    public InternalUsageController(
            UsageService usageService,
            org.springframework.beans.factory.ObjectProvider<ResourceTenantGuard> tenantGuard) {
        this.usageService = usageService;
        this.tenantGuard = tenantGuard;
    }

    @PostMapping("/meters")
    @RequiresPermission("USAGE.WRITE")
    public ApiResponse<MeterView> createMeter(
            @RequestBody(required = false) CreateMeterRequest request) {
        if (request != null) {
            requireTenantAccess(request.tenantId());
        }
        return ApiResponse.ok(usageService.createMeter(request));
    }

    @GetMapping("/meters/{id}")
    @RequiresPermission("USAGE.READ")
    public ApiResponse<MeterView> findMeter(@PathVariable String id) {
        MeterView view = usageService.findMeter(parseUuid(id, "id", "计量项 ID"));
        requireTenantAccess(view.tenantId());
        return ApiResponse.ok(view);
    }

    @GetMapping("/meters")
    @RequiresPermission("USAGE.READ")
    public ResponseEntity<ApiResponse<List<MeterView>>> listMeters(
            @RequestParam(required = false) String tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID requiredTenantId = parseUuid(tenantId, "tenantId", "租户 ID");
        requireTenantAccess(requiredTenantId);
        Page<MeterView> result = usageService.listMeters(requiredTenantId, page, size);
        return paged(result);
    }

    @PostMapping("/events")
    @RequiresPermission("USAGE.WRITE")
    public ApiResponse<UsageEventView> recordEvent(
            @RequestBody(required = false) CreateUsageEventRequest request) {
        if (request != null) {
            requireMeterAccess(request.meterId());
        }
        return ApiResponse.ok(usageService.recordEvent(request));
    }

    @PostMapping("/events/{id}/void")
    @RequiresPermission("USAGE.WRITE")
    public ApiResponse<UsageEventView> voidEvent(
            @PathVariable String id,
            @RequestBody(required = false) VoidUsageEventRequest request) {
        UUID eventId = parseUuid(id, "id", "事件 ID");
        UsageEventView existing = usageService.findEvent(eventId);
        requireMeterAccess(existing.meterId());
        return ApiResponse.ok(usageService.voidEvent(
                eventId, request == null ? null : request.reason()));
    }

    @GetMapping("/events")
    @RequiresPermission("USAGE.READ")
    public ResponseEntity<ApiResponse<List<UsageEventView>>> listEvents(
            @RequestParam(required = false) String meterId,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID requiredMeterId = parseUuid(meterId, "meterId", "计量项 ID");
        UUID requiredCustomerId = parseUuid(customerId, "customerId", "客户 ID");
        Instant fromInstant = parseInstant(from, "from");
        Instant toInstant = parseInstant(to, "to");
        requireMeterAccess(requiredMeterId);
        Page<UsageEventView> result = usageService.listEvents(
                requiredMeterId, requiredCustomerId, fromInstant, toInstant, page, size);
        return paged(result);
    }

    @GetMapping("/aggregate")
    @RequiresPermission("USAGE.READ")
    public ApiResponse<UsageAggregateView> aggregate(
            @RequestParam(required = false) String meterId,
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        UUID requiredMeterId = parseUuid(meterId, "meterId", "计量项 ID");
        UUID requiredCustomerId = parseUuid(customerId, "customerId", "客户 ID");
        Instant fromInstant = parseInstant(from, "from");
        Instant toInstant = parseInstant(to, "to");
        requireMeterAccess(requiredMeterId);
        return ApiResponse.ok(usageService.aggregate(
                requiredMeterId, requiredCustomerId, fromInstant, toInstant));
    }

    private void requireMeterAccess(UUID meterId) {
        if (meterId == null) {
            return;
        }
        MeterView meter = usageService.findMeter(meterId);
        requireTenantAccess(meter.tenantId());
    }

    private void requireTenantAccess(UUID tenantId) {
        tenantGuard.ifAvailable(guard -> guard.requireAccess(tenantId));
    }

    private static <T> ResponseEntity<ApiResponse<List<T>>> paged(Page<T> result) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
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

    private static Instant parseInstant(String rawInstant, String field) {
        if (rawInstant == null || rawInstant.isBlank()) {
            throw invalid(field, "时间不能为空");
        }
        try {
            return Instant.parse(rawInstant);
        } catch (DateTimeParseException exception) {
            throw invalid(field, "时间格式不正确");
        }
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}