package com.barezen.saas.payment.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.provider.PaymentProvider;
import com.barezen.saas.payment.refund.RefundRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

/**
 * 过期回收前先向渠道对账：已扣款的支付记回成功，不再直接取消。
 */
class PaymentExpiryReconciliationTest {

    private final PaymentIntentRepository repository = mock(PaymentIntentRepository.class);
    private final PaymentProvider provider = mock(PaymentProvider.class);
    private final PaymentEventPublisher publisher = mock(PaymentEventPublisher.class);
    private final PaymentService service = new PaymentService(repository,
            mock(RefundRepository.class), Map.of("fake", provider), publisher,
            mock(RefundStateService.class), null);

    @Test
    void paidAtChannelIsMarkedSucceededInsteadOfCancelled() {
        UUID id = UUID.randomUUID();
        PaymentIntentEntity pending = intent(id, PaymentIntentStatus.REQUIRES_CONFIRMATION);
        PaymentIntentEntity succeeded = intent(id, PaymentIntentStatus.SUCCEEDED);
        when(repository.findDueIntentIds(eq(PaymentIntentStatus.REQUIRES_CONFIRMATION),
                any(), any(Pageable.class))).thenReturn(List.of(id));
        when(repository.findById(id)).thenReturn(Optional.of(pending))
                .thenReturn(Optional.of(succeeded));
        when(provider.queryPaid(pending)).thenReturn(Optional.of(true));
        when(repository.transitionStatus(eq(id),
                eq(PaymentIntentStatus.REQUIRES_CONFIRMATION),
                eq(PaymentIntentStatus.SUCCEEDED), any())).thenReturn(1);

        int canceled = service.expireDueIntents();

        verify(publisher).publishIntentSucceeded(succeeded);
        verify(repository, never()).cancelExpiredIntent(any(), any(), any(), any());
        org.junit.jupiter.api.Assertions.assertEquals(0, canceled);
    }

    @Test
    void unpaidAtChannelIsCancelled() {
        UUID id = UUID.randomUUID();
        PaymentIntentEntity pending = intent(id, PaymentIntentStatus.REQUIRES_CONFIRMATION);
        when(repository.findDueIntentIds(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(id));
        when(repository.findById(id)).thenReturn(Optional.of(pending));
        when(provider.queryPaid(pending)).thenReturn(Optional.of(false));
        when(repository.cancelExpiredIntent(eq(id),
                eq(PaymentIntentStatus.REQUIRES_CONFIRMATION),
                eq(PaymentIntentStatus.CANCELED), any())).thenReturn(1);

        int canceled = service.expireDueIntents();

        verify(publisher, never()).publishIntentSucceeded(any());
        org.junit.jupiter.api.Assertions.assertEquals(1, canceled);
    }

    @Test
    void queryFailureFallsBackToCancel() {
        UUID id = UUID.randomUUID();
        PaymentIntentEntity pending = intent(id, PaymentIntentStatus.REQUIRES_CONFIRMATION);
        when(repository.findDueIntentIds(any(), any(), any(Pageable.class)))
                .thenReturn(List.of(id));
        when(repository.findById(id)).thenReturn(Optional.of(pending));
        when(provider.queryPaid(pending)).thenThrow(new IllegalStateException("channel down"));
        when(repository.cancelExpiredIntent(any(), any(), any(), any())).thenReturn(1);

        int canceled = service.expireDueIntents();

        verify(repository).cancelExpiredIntent(eq(id),
                eq(PaymentIntentStatus.REQUIRES_CONFIRMATION),
                eq(PaymentIntentStatus.CANCELED), any());
        org.junit.jupiter.api.Assertions.assertEquals(1, canceled);
    }

    private static PaymentIntentEntity intent(UUID id, PaymentIntentStatus status) {
        PaymentIntentEntity entity = new PaymentIntentEntity();
        entity.setId(id);
        entity.setTenantId(UUID.randomUUID());
        entity.setCustomerId(UUID.randomUUID());
        entity.setProvider("fake");
        entity.setStatus(status);
        entity.setAmount(1000L);
        entity.setCurrency("CNY");
        entity.setIdempotencyKey("expiry-" + id);
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        return entity;
    }
}
