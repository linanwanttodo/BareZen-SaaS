package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 退款状态机单元测试：预占、幂等重放、成功落库与失败退避。
 */
class RefundStateServiceTest {

    private final PaymentIntentRepository intentRepository =
            mock(PaymentIntentRepository.class);
    private final RefundRepository refundRepository = mock(RefundRepository.class);
    private final PaymentEventPublisher publisher = mock(PaymentEventPublisher.class);
    private RefundStateService service;
    private UUID intentId;

    @BeforeEach
    void setUp() {
        service = new RefundStateService(intentRepository, refundRepository, publisher);
        intentId = UUID.randomUUID();
    }

    @Test
    void unknownRefundIsNotResetToPendingOnReplay() {
        when(intentRepository.findByIdForUpdate(intentId))
                .thenReturn(Optional.of(intent(1000, PaymentIntentStatus.SUCCEEDED)));
        RefundEntity unknown = new RefundEntity();
        unknown.setId(UUID.randomUUID());
        unknown.setPaymentIntentId(intentId);
        unknown.setAmount(400L);
        unknown.setStatus(RefundStatus.UNKNOWN);
        when(refundRepository.findByTenantIdAndIdempotencyKey(any(), eq("key-unknown")))
                .thenReturn(Optional.of(unknown));

        RefundStateService.Reservation reservation =
                service.reserve(intentId, 400, "reason", "key-unknown");

        assertTrue(reservation.replayed());
        assertEquals(RefundStatus.UNKNOWN, reservation.refund().getStatus());
        verify(refundRepository, never()).saveAndFlush(unknown);
    }

    @Test
    void reservesNewRefundAndIncludesPendingInLimit() {
        when(intentRepository.findByIdForUpdate(intentId))
                .thenReturn(Optional.of(intent(1000, PaymentIntentStatus.SUCCEEDED)));
        when(refundRepository.findByTenantIdAndIdempotencyKey(any(), eq("key-1"))).thenReturn(Optional.empty());
        when(refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                intentId, List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING, RefundStatus.UNKNOWN)))
                .thenReturn(600L);

        RefundStateService.Reservation reservation =
                service.reserve(intentId, 400, "reason", "key-1");

        assertTrue(reservation.refund().getStatus() == RefundStatus.PENDING);
        assertNotNull(reservation.refund().getNextRetryAt());
        verify(refundRepository).saveAndFlush(any(RefundEntity.class));
    }

    @Test
    void rejectsWhenPendingReservationsExceedRemaining() {
        when(intentRepository.findByIdForUpdate(intentId))
                .thenReturn(Optional.of(intent(1000, PaymentIntentStatus.SUCCEEDED)));
        when(refundRepository.findByTenantIdAndIdempotencyKey(any(), eq("key-2"))).thenReturn(Optional.empty());
        when(refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                intentId, List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING, RefundStatus.UNKNOWN)))
                .thenReturn(900L);

        assertThrows(BareZenException.class,
                () -> service.reserve(intentId, 200, "reason", "key-2"));
        verify(refundRepository, never()).saveAndFlush(any());
    }

    @Test
    void replayedSucceededRefundReturnsWithoutReservation() {
        RefundEntity existing = refund(RefundStatus.SUCCEEDED, 400);
        when(intentRepository.findByIdForUpdate(intentId))
                .thenReturn(Optional.of(intent(1000, PaymentIntentStatus.PARTIALLY_REFUNDED)));
        when(refundRepository.findByTenantIdAndIdempotencyKey(any(), eq("key-3"))).thenReturn(Optional.of(existing));

        RefundStateService.Reservation reservation =
                service.reserve(intentId, 400, "reason", "key-3");

        assertTrue(reservation.replayed());
        assertTrue(reservation.refund().getStatus() == RefundStatus.SUCCEEDED);
        verify(refundRepository, never()).saveAndFlush(any());
    }

    @Test
    void reReserveStopsWhenRemainingInsufficient() {
        RefundEntity existing = refund(RefundStatus.FAILED, 600);
        when(intentRepository.findByIdForUpdate(intentId))
                .thenReturn(Optional.of(intent(1000, PaymentIntentStatus.PARTIALLY_REFUNDED)));
        when(refundRepository.findByTenantIdAndIdempotencyKey(any(), eq("key-retry")))
                .thenReturn(Optional.of(existing));
        when(refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                intentId, List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING, RefundStatus.UNKNOWN)))
                .thenReturn(600L);

        assertThrows(BareZenException.class,
                () -> service.reserve(intentId, 600, "reason", "key-retry"));

        assertNull(existing.getNextRetryAt());
        assertEquals("可退余额不足，停止重试", existing.getLastError());
        verify(refundRepository).saveAndFlush(existing);
    }

    @Test
    void finalizeSuccessUpdatesIntentAndPublishes() {
        PaymentIntentEntity intent = intent(1000, PaymentIntentStatus.SUCCEEDED);
        RefundEntity refund = refund(RefundStatus.PENDING, 1000);
        when(intentRepository.findByIdForUpdate(intentId)).thenReturn(Optional.of(intent));
        when(refundRepository.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));
        when(refundRepository.sumAmountByPaymentIntentIdAndStatus(
                intentId, RefundStatus.SUCCEEDED)).thenReturn(1000L);

        RefundEntity result = service.finalizeSuccess(intentId, refund.getId(), "provider-ref");

        assertEquals(RefundStatus.SUCCEEDED, result.getStatus());
        assertEquals("provider-ref", result.getProviderReference());
        assertEquals(PaymentIntentStatus.REFUNDED, intent.getStatus());
        verify(publisher).publishRefundSucceeded(intent, refund, 1000L);
    }

    @Test
    void markFailedSchedulesRetryAndPublishes() {
        PaymentIntentEntity intent = intent(1000, PaymentIntentStatus.SUCCEEDED);
        RefundEntity refund = refund(RefundStatus.PENDING, 400);
        when(intentRepository.findByIdForUpdate(intentId)).thenReturn(Optional.of(intent));
        when(refundRepository.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));

        RefundEntity result = service.markFailed(intentId, refund.getId(), "渠道失败", true);

        assertEquals(RefundStatus.FAILED, result.getStatus());
        assertEquals(1, result.getRetryCount());
        assertNotNull(result.getNextRetryAt());
        verify(publisher).publishRefundFailed(intent, refund, "渠道失败");
    }

    @Test
    void markFailedWithoutRetryLeavesNoNextRetry() {
        PaymentIntentEntity intent = intent(1000, PaymentIntentStatus.SUCCEEDED);
        RefundEntity refund = refund(RefundStatus.PENDING, 400);
        when(intentRepository.findByIdForUpdate(intentId)).thenReturn(Optional.of(intent));
        when(refundRepository.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));

        RefundEntity result = service.markFailed(intentId, refund.getId(),
                "状态未知，需人工核对", false);

        assertEquals(RefundStatus.FAILED, result.getStatus());
        assertNull(result.getNextRetryAt());
    }

    @Test
    void markPendingWithErrorCountsAttempt() {
        RefundEntity refund = refund(RefundStatus.PENDING, 400);
        when(refundRepository.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));

        RefundEntity result = service.markPending(refund.getId(), "provider-ref", "查询失败");

        assertEquals(RefundStatus.PENDING, result.getStatus());
        assertEquals(1, result.getRetryCount());
        assertEquals("provider-ref", result.getProviderReference());
        assertNotNull(result.getNextRetryAt());
    }

    private PaymentIntentEntity intent(long amount, PaymentIntentStatus status) {
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(intentId);
        intent.setTenantId(UUID.randomUUID());
        intent.setAmount(amount);
        intent.setCurrency("CNY");
        intent.setStatus(status);
        return intent;
    }

    private RefundEntity refund(RefundStatus status, long amount) {
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setPaymentIntentId(intentId);
        refund.setAmount(amount);
        refund.setStatus(status);
        refund.setIdempotencyKey("key-" + UUID.randomUUID());
        refund.setCreatedAt(Instant.now());
        return refund;
    }
}
