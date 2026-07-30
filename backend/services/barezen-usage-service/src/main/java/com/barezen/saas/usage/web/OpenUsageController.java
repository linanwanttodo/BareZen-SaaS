package com.barezen.saas.usage.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.usage.meter.MeterEntity;
import com.barezen.saas.usage.meter.MeterRepository;
import com.barezen.saas.usage.service.UsageService;
import com.barezen.saas.common.web.security.PermittedInternal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：用量聚合查询。
 */
@RestController
@PermittedInternal
@RequestMapping("/internal-api/v1/open/usage")
public class OpenUsageController {

    private final UsageService usageService;
    private final MeterRepository meterRepository;

    public OpenUsageController(UsageService usageService, MeterRepository meterRepository) {
        this.usageService = usageService;
        this.meterRepository = meterRepository;
    }

    /**
     * 在当前 API Key 所属租户下上报用量事件。
     */
    @PostMapping("/records")
    public ApiResponse<UsageEventView> recordEvent(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestBody CreateUsageEventRequest request) {
        return ApiResponse.ok(usageService.recordEventForTenant(
                parseUuid(tenantId), request));
    }

    @GetMapping("/aggregate")
    public ApiResponse<UsageAggregateView> aggregate(
            @RequestHeader("X-BareZen-Tenant-Id") String tenantId,
            @RequestParam String meterId,
            @RequestParam String customerId,
            @RequestParam String from,
            @RequestParam String to) {
        UUID tenant = parseUuid(tenantId);
        UUID meter = parseUuid(meterId);
        UUID customer = parseUuid(customerId);
        // 计量项必须属于当前租户；聚合查询本身按租户的计量项过滤，
        // 外来客户只能得到 0，不存在跨租户泄露，零用量客户按教程 62 契约返回 0 而非 404
        MeterEntity entity = meterRepository.findById(meter).orElseThrow(OpenUsageController::notFound);
        if (!entity.getTenantId().equals(tenant)) {
            throw notFound();
        }
        return ApiResponse.ok(usageService.aggregate(meter, customer,
                parseInstant(from, "from"), parseInstant(to, "to")));
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("id", "标识格式不正确"));
        }
    }

    private static BareZenException notFound() {
        // 两个归属标识都不指明具体缺失对象，避免调用方推断出其他租户对象是否存在
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "资源不存在",
                Map.of("meterId", "该租户下计量项不存在",
                        "customerId", "该租户下客户不存在"));
    }

    private static Instant parseInstant(String value, String field) {
        try {
            return Instant.parse(value);
        } catch (RuntimeException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, "时间必须是 ISO-8601 格式"));
        }
    }
}
