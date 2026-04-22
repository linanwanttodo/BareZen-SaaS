package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 退款失败记录单元测试。
 */
class RefundFailureRecorderTest {

    @Test
    void savesFailedRefundAndPublishesEvent() {
        RefundRepository repository = mock(RefundRepository.class);
        PaymentEventPublisher publisher = mock(PaymentEventPublisher.class);
        when(repository.findByIdempotencyKey("key-1")).thenReturn(Optional.empty());
        RefundFailureRecorder recorder = new RefundFailureRecorder(repository, publisher);
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(UUID.randomUUID());
        intent.setCustomerId(UUID.randomUUID());
        intent.setCurrency("CNY");
        UUID refundId = UUID.randomUUID();

        recorder.record(intent, refundId, 500, "测试", "key-1", "渠道退款失败");

        ArgumentCaptor<RefundEntity> captor = ArgumentCaptor.forClass(RefundEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(refundId, captor.getValue().getId());
        assertEquals(RefundStatus.FAILED, captor.getValue().getStatus());
        assertEquals("渠道退款失败", captor.getValue().getLastError());
        assertEquals(500, captor.getValue().getAmount());
        assertEquals(1, captor.getValue().getRetryCount());
        org.junit.jupiter.api.Assertions.assertNotNull(captor.getValue().getNextRetryAt());
        verify(publisher).publishRefundFailed(any(), any(), any());
    }
}
