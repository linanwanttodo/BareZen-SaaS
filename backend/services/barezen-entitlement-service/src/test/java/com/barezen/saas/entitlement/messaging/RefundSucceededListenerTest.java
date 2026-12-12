package com.barezen.saas.entitlement.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.entitlement.service.RefundRevocationService;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;

/**
 * 全额退款撤销权益：只允许按订阅撤销，缺少归属时不按客户全量撤销。
 */
class RefundSucceededListenerTest {

    private final RefundRevocationService revocationService = mock(RefundRevocationService.class);
    private final RefundSucceededListener listener = new RefundSucceededListener(revocationService);

    @Test
    void revokesOnlyBySubscription() {
        UUID subscriptionId = UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("fullRefund", true);
        data.put("subscriptionId", subscriptionId.toString());
        data.put("customerId", UUID.randomUUID().toString());

        listener.onMessage(message(data));

        verify(revocationService).revokeActiveEntitlementsBySubscription(subscriptionId);
        verify(revocationService, never()).revokeActiveEntitlements(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void missingSubscriptionDoesNotRevokeWholeCustomer() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("fullRefund", true);
        data.put("customerId", UUID.randomUUID().toString());

        listener.onMessage(message(data));

        verifyNoInteractions(revocationService);
    }

    private static Message message(Map<String, Object> data) {
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(),
                EventTypes.PAYMENT_REFUND_SUCCEEDED, 1, Instant.now(), "test", null,
                "payment", UUID.randomUUID().toString(), null, null, data);
        return MessageBuilder.withBody(EnvelopeCodec.encode(envelope)).build();
    }
}
