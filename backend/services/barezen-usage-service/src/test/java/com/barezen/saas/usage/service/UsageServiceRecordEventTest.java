package com.barezen.saas.usage.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.usage.event.UsageEventEntity;
import com.barezen.saas.usage.event.UsageEventRepository;
import com.barezen.saas.usage.meter.MeterEntity;
import com.barezen.saas.usage.meter.MeterRepository;
import com.barezen.saas.usage.web.CreateUsageEventRequest;
import com.barezen.saas.usage.web.UsageEventView;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * 用量上报幂等重放单元测试。
 *
 * <p>用唯一约束冲突模拟并发同键上报的输家路径：内容一致按幂等重放返回已有事件，
 * 内容不一致或已作废才返回冲突。</p>
 */
class UsageServiceRecordEventTest {

    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");
    private static final UUID METER_ID = UUID.randomUUID();
    private static final UUID CUSTOMER_ID = UUID.randomUUID();
    private static final String IDEMPOTENCY_KEY = "idem-"
            + UUID.randomUUID().toString().substring(0, 12);

    private MeterRepository meterRepository;
    private UsageEventRepository usageEventRepository;
    private UsageEventWriter writer;
    private UsageService service;

    @BeforeEach
    void setUp() {
        meterRepository = mock(MeterRepository.class);
        usageEventRepository = mock(UsageEventRepository.class);
        writer = mock(UsageEventWriter.class);
        service = new UsageService(meterRepository, usageEventRepository, writer);
        when(meterRepository.findById(METER_ID)).thenReturn(Optional.of(meter()));
    }

    @Test
    void winnerEventReturnedWhenInsertLosesIdempotencyRace() {
        UsageEventEntity existing = event(CUSTOMER_ID, 7L);
        when(usageEventRepository.findByMeterIdAndIdempotencyKey(METER_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(writer.insert(any())).thenThrow(new DataIntegrityViolationException(
                "uk_usage_events_meter_key"));

        UsageEventView view = service.recordEvent(request(CUSTOMER_ID, 7L));

        assertEquals(existing.getId(), view.id());
        assertEquals(7L, view.quantity());
        assertEquals(IDEMPOTENCY_KEY, view.idempotencyKey());
    }

    @Test
    void sameKeyWithDifferentPayloadReturnsConflict() {
        UsageEventEntity existing = event(CUSTOMER_ID, 7L);
        when(usageEventRepository.findByMeterIdAndIdempotencyKey(METER_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(writer.insert(any())).thenThrow(new DataIntegrityViolationException(
                "uk_usage_events_meter_key"));

        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.recordEvent(request(CUSTOMER_ID, 8L)));

        assertEquals(CommonErrorCode.CONFLICT, exception.errorCode());
        assertTrue(exception.details().containsKey("idempotencyKey"));
    }

    @Test
    void sameKeyWithDifferentCustomerReturnsConflict() {
        UsageEventEntity existing = event(CUSTOMER_ID, 7L);
        when(usageEventRepository.findByMeterIdAndIdempotencyKey(METER_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(writer.insert(any())).thenThrow(new DataIntegrityViolationException(
                "uk_usage_events_meter_key"));

        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.recordEvent(request(UUID.randomUUID(), 7L)));

        assertEquals(CommonErrorCode.CONFLICT, exception.errorCode());
    }

    @Test
    void voidedWinnerEventReturnsConflict() {
        UsageEventEntity existing = event(CUSTOMER_ID, 7L);
        existing.setVoidedAt(NOW);
        when(usageEventRepository.findByMeterIdAndIdempotencyKey(METER_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty(), Optional.of(existing));
        when(writer.insert(any())).thenThrow(new DataIntegrityViolationException(
                "uk_usage_events_meter_key"));

        BareZenException exception = assertThrows(BareZenException.class,
                () -> service.recordEvent(request(CUSTOMER_ID, 7L)));

        assertEquals(CommonErrorCode.CONFLICT, exception.errorCode());
    }

    @Test
    void insertsEventWithoutConflict() {
        when(usageEventRepository.findByMeterIdAndIdempotencyKey(METER_ID, IDEMPOTENCY_KEY))
                .thenReturn(Optional.empty());
        when(writer.insert(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UsageEventView view = service.recordEvent(request(CUSTOMER_ID, 7L));

        assertEquals(7L, view.quantity());
        assertNull(view.voidedAt());
        assertEquals(IDEMPOTENCY_KEY, view.idempotencyKey());
    }

    private static CreateUsageEventRequest request(UUID customerId, long quantity) {
        return new CreateUsageEventRequest(METER_ID, customerId, quantity,
                NOW.minusSeconds(60), IDEMPOTENCY_KEY, null);
    }

    private static UsageEventEntity event(UUID customerId, long quantity) {
        UsageEventEntity entity = new UsageEventEntity();
        entity.setId(UUID.randomUUID());
        entity.setMeterId(METER_ID);
        entity.setCustomerId(customerId);
        entity.setQuantity(quantity);
        entity.setOccurredAt(NOW.minusSeconds(60));
        entity.setIdempotencyKey(IDEMPOTENCY_KEY);
        entity.setCreatedAt(NOW);
        return entity;
    }

    private static MeterEntity meter() {
        MeterEntity meter = new MeterEntity();
        meter.setId(METER_ID);
        meter.setTenantId(UUID.randomUUID());
        meter.setCode("api-calls");
        meter.setName("接口调用");
        meter.setUnit("requests");
        meter.setStatus("ACTIVE");
        meter.setCreatedAt(NOW);
        return meter;
    }
}
