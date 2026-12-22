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
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
    private final UsageEventWriter usageEventWriter;

    public UsageService(MeterRepository meterRepository,
                        UsageEventRepository usageEventRepository,
                        UsageEventWriter usageEventWriter) {
        this.meterRepository = meterRepository;
        this.usageEventRepository = usageEventRepository;
        this.usageEventWriter = usageEventWriter;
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
     * 按租户分页查询计量项，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<MeterView> listMeters(UUID tenantId, int page, int size) {
        UUID requiredTenantId = requireId(tenantId, "tenantId", "租户 ID");
        return meterRepository.findByTenantIdOrderByCreatedAtDesc(requiredTenantId,
                        pageRequest(page, size))
                .map(UsageService::toView);
    }

    /**
     * 在指定租户下上报用量事件。计量项必须属于该租户。
     */
    public UsageEventView recordEventForTenant(UUID tenantId, CreateUsageEventRequest request) {
        UUID requiredTenantId = requireId(tenantId, "tenantId", "租户 ID");
        UUID meterId = requireId(request == null ? null : request.meterId(),
                "meterId", "计量项 ID");
        MeterEntity meter = requireMeter(meterId);
        if (!meter.getTenantId().equals(requiredTenantId)) {
            throw meterNotFound();
        }
        return recordEvent(request);
    }

    /**
     * 上报用量事件。同幂等键重复上报时返回已有事件。
     *
     * <p>并发同键上报时，写入事务以独立短事务提交；唯一约束冲突后回查已有事件，
     * 内容一致按幂等重放返回，不一致或已作废才返回冲突。</p>
     */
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
            return replay(existing, customerId, quantity);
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
        try {
            return toView(usageEventWriter.insert(event));
        } catch (DataIntegrityViolationException exception) {
            UsageEventEntity winner = usageEventRepository
                    .findByMeterIdAndIdempotencyKey(meterId, idempotencyKey)
                    .orElse(null);
            if (winner == null) {
                throw idempotencyConflict();
            }
            return replay(winner, customerId, quantity);
        }
    }

    /**
     * 按 ID 查询用量事件。
     */
    @Transactional(readOnly = true)
    public UsageEventView findEvent(UUID eventId) {
        return toView(requireEvent(eventId));
    }

    /**
     * 作废用量事件。软作废保留原始记录，聚合排除已作废事件；
     * 重复作废幂等返回当前视图。
     */
    @Transactional
    public UsageEventView voidEvent(UUID eventId, String rawReason) {
        UsageEventEntity event = requireEvent(eventId);
        if (event.getVoidedAt() != null) {
            return toView(event);
        }
        event.setVoidedAt(Instant.now());
        event.setVoidReason(UsageRules.normalizeVoidReason(rawReason));
        usageEventRepository.save(event);
        return toView(event);
    }

    /**
     * 按计量项、客户与时间区间分页查询事件，按发生时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<UsageEventView> listEvents(UUID meterId, UUID customerId,
                                           Instant from, Instant to, int page, int size) {
        UUID requiredMeterId = requireId(meterId, "meterId", "计量项 ID");
        UUID requiredCustomerId = requireId(customerId, "customerId", "客户 ID");
        UsageRules.requireRange(from, to);
        return usageEventRepository
                .findEventsInWindow(
                        requiredMeterId, requiredCustomerId, from, to, pageRequest(page, size))
                .map(UsageService::toView);
    }

    private static PageRequest pageRequest(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return PageRequest.of(Math.max(page, 0), safeSize);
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

    private static UsageEventView replay(UsageEventEntity existing, UUID customerId,
                                         long quantity) {
        if (existing.getVoidedAt() != null) {
            throw voidedIdempotencyConflict();
        }
        if (!existing.getCustomerId().equals(customerId)
                || existing.getQuantity() != quantity) {
            throw idempotencyConflict();
        }
        return toView(existing);
    }

    private MeterEntity requireMeter(UUID meterId) {
        return meterRepository.findById(requireId(meterId, "meterId", "计量项 ID"))
                .orElseThrow(UsageService::meterNotFound);
    }

    private UsageEventEntity requireEvent(UUID eventId) {
        return usageEventRepository.findById(requireId(eventId, "id", "事件 ID"))
                .orElseThrow(UsageService::eventNotFound);
    }

    private static MeterView toView(MeterEntity meter) {
        return new MeterView(meter.getId(), meter.getTenantId(), meter.getCode(),
                meter.getName(), meter.getUnit(), meter.getStatus(), meter.getCreatedAt());
    }

    private static UsageEventView toView(UsageEventEntity event) {
        return new UsageEventView(event.getId(), event.getMeterId(), event.getCustomerId(),
                event.getQuantity(), event.getOccurredAt(), event.getIdempotencyKey(),
                event.getProperties(), event.getCreatedAt(), event.getVoidedAt(),
                event.getVoidReason());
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

    private static BareZenException eventNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "用量事件不存在", Map.of("id", "用量事件不存在"));
    }

    private static BareZenException idempotencyConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "幂等键已被使用",
                Map.of("idempotencyKey", "同一计量项下该幂等键已用于不同的事件内容"));
    }

    private static BareZenException voidedIdempotencyConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "幂等键对应事件已作废",
                Map.of("idempotencyKey", "该幂等键对应的事件已作废，不能重复上报"));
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