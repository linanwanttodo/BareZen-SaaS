package com.barezen.saas.usage.web;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import com.barezen.saas.usage.meter.MeterEntity;
import com.barezen.saas.usage.meter.MeterRepository;
import com.barezen.saas.usage.service.UsageService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放 API：用量聚合查询。
 */
@RestController
@RequestMapping("/internal-api/v1/open/usage")
public class OpenUsageController {

    private final UsageService usageService;
    private final MeterRepository meterRepository;

    public OpenUsageController(UsageService usageService, MeterRepository meterRepository) {
        this.usageService = usageService;
        this.meterRepository = meterRepository;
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
        MeterEntity entity = meterRepository.findById(meter)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "计量项不存在", Map.of("meterId", "计量项不存在")));
        if (!entity.getTenantId().equals(tenant)) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "计量项不存在", Map.of("meterId", "计量项不存在"));
        }
        return ApiResponse.ok(usageService.aggregate(meter, parseUuid(customerId),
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

    private static Instant parseInstant(String value, String field) {
        try {
            return Instant.parse(value);
        } catch (RuntimeException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of(field, "时间必须是 ISO-8601 格式"));
        }
    }
}
