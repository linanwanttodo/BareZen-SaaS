package com.barezen.saas.payment.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.outbox.OutboxEventEntity;
import com.barezen.saas.payment.outbox.OutboxEventRepository;
import com.barezen.saas.payment.refund.RefundEntity;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 支付事件生产者契约：写入 Outbox 的事件类型必须与 {@link EventTypes} 登记一致。
 */
class PaymentEventPublisherTest {

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);

    @Test
    void storesIntentSucceededUnderRegisteredType() {
        new PaymentEventPublisher(repository, true).publishIntentSucceeded(intent());

        assertEquals(EventTypes.PAYMENT_INTENT_SUCCEEDED, savedEventType());
    }

    @Test
    void storesRefundSucceededUnderRegisteredType() {
        new PaymentEventPublisher(repository, true)
                .publishRefundSucceeded(intent(), refund(), 500L);

        assertEquals(EventTypes.PAYMENT_REFUND_SUCCEEDED, savedEventType());
    }

    @Test
    void storesRefundFailedUnderRegisteredType() {
        new PaymentEventPublisher(repository, true)
                .publishRefundFailed(intent(), refund(), "渠道失败");

        assertEquals(EventTypes.PAYMENT_REFUND_FAILED, savedEventType());
    }

    @Test
    void writesNothingWhenEventsDisabled() {
        PaymentEventPublisher publisher = new PaymentEventPublisher(repository, false);

        publisher.publishIntentSucceeded(intent());
        publisher.publishRefundSucceeded(intent(), refund(), 500L);
        publisher.publishRefundFailed(intent(), refund(), "渠道失败");

        verify(repository, never()).save(any());
    }

    private String savedEventType() {
        ArgumentCaptor<OutboxEventEntity> captor =
                ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repository).save(captor.capture());
        return captor.getValue().getEventType();
    }

    private static PaymentIntentEntity intent() {
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(UUID.randomUUID());
        intent.setCustomerId(UUID.randomUUID());
        intent.setAmount(1000L);
        intent.setCurrency("CNY");
        return intent;
    }

    private static RefundEntity refund() {
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setAmount(500L);
        return refund;
    }
}
