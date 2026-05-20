package com.barezen.saas.entitlement.messaging;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.entitlement.service.RefundRevocationService;
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;

/**
 * 订阅事件驱动权益授予与撤销的单元测试。
 */
class SubscriptionEntitlementListenerTest {

    private final SubscriptionEntitlementService entitlementService =
            mock(SubscriptionEntitlementService.class);
    private final RefundRevocationService revocationService =
            mock(RefundRevocationService.class);
    private final SubscriptionEntitlementListener listener =
            new SubscriptionEntitlementListener(entitlementService, revocationService);

    @Test
    void grantsOnCreatedEvent() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-01T00:00:00Z");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantId", tenantId.toString());
        data.put("customerId", customerId.toString());
        data.put("subscriptionId", subscriptionId.toString());
        data.put("planId", planId.toString());
        data.put("currentPeriodStart", start.toString());
        data.put("currentPeriodEnd", end.toString());

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_CREATED, data));

        verify(entitlementService).grantForSubscription(
                tenantId, customerId, subscriptionId, planId, start, end);
        verifyNoInteractions(revocationService);
    }

    @Test
    void revokesSubscriptionOnCanceledEvent() {
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customerId", customerId.toString());
        data.put("subscriptionId", subscriptionId.toString());

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_CANCELED, data));

        verify(revocationService).revokeActiveEntitlementsBySubscription(subscriptionId);
        verifyNoInteractions(entitlementService);
    }

    @Test
    void revokesSubscriptionOnPausedEvent() {
        UUID subscriptionId = UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customerId", UUID.randomUUID().toString());
        data.put("subscriptionId", subscriptionId.toString());

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_PAUSED, data));

        verify(revocationService).revokeActiveEntitlementsBySubscription(subscriptionId);
    }

    @Test
    void resumesPausedSubscriptionKeepingUsage() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-11T00:00:00Z");
        Instant end = Instant.parse("2026-12-11T00:00:00Z");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantId", tenantId.toString());
        data.put("customerId", customerId.toString());
        data.put("subscriptionId", subscriptionId.toString());
        data.put("planId", planId.toString());
        data.put("currentPeriodStart", start.toString());
        data.put("currentPeriodEnd", end.toString());
        data.put("detail", "fromPause;pausedSeconds=3600");

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_RESUMED, data));

        verify(entitlementService).resumeForSubscription(
                tenantId, customerId, subscriptionId, planId, start, end);
    }

    @Test
    void ignoresUnrelatedEvent() {
        listener.onMessage(message("payment.intent.succeeded", Map.of()));

        verifyNoInteractions(entitlementService, revocationService);
    }

    private static Message message(String eventType, Map<String, Object> data) {
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(), eventType, 1,
                Instant.now(), "test", null, "subscription", UUID.randomUUID().toString(),
                null, null, data);
        return MessageBuilder.withBody(EnvelopeCodec.encode(envelope)).build();
    }
}
