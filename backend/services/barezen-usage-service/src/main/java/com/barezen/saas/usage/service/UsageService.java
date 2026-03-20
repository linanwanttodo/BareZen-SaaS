package com.barezen.saas.usage.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.usage.event.UsageAggregate;
import com.barezen.saas.usage.event.UsageEventEntity;
import com.barezen.saas.usage.event.UsageEventRepository;
import com.barezen.saas.usage.meter.MeterEntity;
import com.barezen.saas.usage.meter.MeterRepository;
import com.barezen.saas.usage.web.CreateMeterRequest;
import com.barezen.saas.usage.web.CreateUsageEventRequest;
import com.barezen.saas.usage.web.MeterView;
import com.barezen.saas.usage.web.UsageAggregateView;
import com.barezen.saas.usage.web.UsageEventView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用量业务：计量项维护、事件上报、条件查询与聚合。
 */
@Service
public class UsageService {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String METER_STATUS_ACTIVE = "ACTIVE";

    private final MeterRepository meterRepository;
    private final UsageEventRepository usageEventRepository;

    public UsageService(MeterRepository meterRepository,
                        UsageEventRepository usageEventRepository) {
        this.meterRepository = meterRepository;
        this.usageEventRepository = usageEventRepository;
    }

    /**
     * 创建计量项，同一租户下编码唯一。
     */
    @Transactional
    public MeterView createMeter(CreateMeterRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID tenantId = requireId(request.tenantId(), "tenantId", "租户 ID");
        String code = UsageRules.requireCode(request.code());
        String name = UsageRules.requireName(request.name());
        String unit = UsageRules.requireUnit(request.unit());
        if (meterRepository.existsByTenantIdAndCode(tenantId, code)) {
            throw codeConflict();
        }

        MeterEntity meter = new MeterEntity();
        meter.setId(UUID.randomUUID());
        meter.setTenantId(tenantId);
        meter.setCode(code);
        meter.setName(name);
        meter.setUnit(unit);
        meter.setStatus(METER_STATUS_ACTIVE);
        meter.setCreatedAt(Instant.now());
        try {
            meterRepository.saveAndFlush(meter);
        } catch (DataIntegrityViolationException exception) {
            throw codeConflict();
        }
        return toView(meter);
    }

    /**
     * 按 ID 查询计量项。
     */
    @Transactional(readOnly = true)
    public MeterView findMeter(UUID meterId) {
        return toView(requireMeter(meterId));
    }

    /**
     * 按租户查询计量项，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public List<MeterView> listMeters(UUID tenantId) {
        UUID requiredTenantId = requireId(tenantId, "tenantId", "租户 ID");
        return meterRepository.findByTenantIdOrderByCreatedAtDesc(requiredTenantId)
                .stream()
                .map(UsageService::toView)
                .toList();
    }

    /**
     * 上报用量事件。同幂等键重复上报时返回已有事件。
     */
    @Transactional
    public UsageEventView recordEvent(CreateUsageEventRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID meterId = requireId(request.meterId(), "meterId", "计量项 ID");
        UUID customerId = requireId(request.customerId(), "customerId", "客户 ID");
        long quantity = UsageRules.requireQuantity(request.quantity());
        Instant occurredAt = UsageRules.requireOccurredAt(request.occurredAt(), Instant.now());
        String idempotencyKey = UsageRules.requireIdempotencyKey(request.idempotencyKey());
        String properties = UsageRules.requireProperties(request.properties());

        UsageEventEntity existing = usageEventRepository
                .findByMeterIdAndIdempotencyKey(meterId, idempotencyKey)
                .orElse(null);
        if (existing != null) {
            if (!existing.getCustomerId().equals(customerId)
                    || existing.getQuantity() != quantity) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "幂等键已被使用",
                        Map.of("idempotencyKey", "同一计量项下该幂等键已用于不同的事件内容"));
            }
            return toView(existing);
        }
        requireMeter(meterId);

        UsageEventEntity event = new UsageEventEntity();
        event.setId(UUID.randomUUID());
        event.setMeterId(meterId);
        event.setCustomerId(customerId);
        event.setQuantity(quantity);
        event.setOccurredAt(occurredAt);
        event.setIdempotencyKey(idempotencyKey);
        event.setProperties(properties);
        event.setCreatedAt(Instant.now());
        usageEventRepository.save(event);
        return toView(event);
    }

    /**
     * 按计量项、客户与时间区间查询事件，按记录时间倒序，最多 200 条。
     */
    @Transactional(readOnly = true)
    public List<UsageEventView> listEvents(UUID meterId, UUID customerId,
                                           Instant from, Instant to) {
        UUID requiredMeterId = requireId(meterId, "meterId", "计量项 ID");
        UUID requiredCustomerId = requireId(customerId, "customerId", "客户 ID");
        UsageRules.requireRange(from, to);
        return usageEventRepository
                .findTop200ByMeterIdAndCustomerIdAndOccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtDesc(
                        requiredMeterId, requiredCustomerId, from, to)
                .stream()
                .map(UsageService::toView)
                .toList();
    }

    /**
     * 按计量项、客户与时间区间聚合，使用数据库聚合查询。
     */
    @Transactional(readOnly = true)
    public UsageAggregateView aggregate(UUID meterId, UUID customerId,
                                        Instant from, Instant to) {
        UUID requiredMeterId = requireId(meterId, "meterId", "计量项 ID");
        UUID requiredCustomerId = requireId(customerId, "customerId", "客户 ID");
        UsageRules.requireRange(from, to);
        UsageAggregate result = usageEventRepository.aggregate(
                requiredMeterId, requiredCustomerId, from, to);
        long total = result == null ? 0L : result.getTotal();
        long eventCount = result == null ? 0L : result.getEventCount();
        return new UsageAggregateView(total, eventCount);
    }

    private MeterEntity requireMeter(UUID meterId) {
        return meterRepository.findById(requireId(meterId, "meterId", "计量项 ID"))
                .orElseThrow(UsageService::meterNotFound);
    }

    private static MeterView toView(MeterEntity meter) {
        return new MeterView(meter.getId(), meter.getTenantId(), meter.getCode(),
                meter.getName(), meter.getUnit(), meter.getStatus(), meter.getCreatedAt());
    }

    private static UsageEventView toView(UsageEventEntity event) {
        return new UsageEventView(event.getId(), event.getMeterId(), event.getCustomerId(),
                event.getQuantity(), event.getOccurredAt(), event.getIdempotencyKey(),
                event.getProperties(), event.getCreatedAt());
    }

    private static UUID requireId(UUID id, String field, String label) {
        if (id == null) {
            throw invalid(field, label + "不能为空");
        }
        return id;
    }

    private static BareZenException meterNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "计量项不存在", Map.of("id", "计量项不存在"));
    }

    private static BareZenException codeConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "计量项编码已存在", Map.of("code", "同租户下计量项编码已存在"));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}