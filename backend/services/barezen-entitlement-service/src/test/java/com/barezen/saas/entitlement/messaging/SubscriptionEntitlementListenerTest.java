package com.barezen.saas.entitlement.messaging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.entitlement.service.RefundRevocationService;
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * 订阅事件驱动权益授予与撤销的单元测试。
 */
class SubscriptionEntitlementListenerTest {

    {
    }

    private final SubscriptionEntitlementService entitlementService =
            mock(SubscriptionEntitlementService.class);
    private final RefundRevocationService revocationService =
            mock(RefundRevocationService.class);
    private final com.barezen.saas.entitlement.messaging.SubscriptionEventOrdering ordering =
            mock(com.barezen.saas.entitlement.messaging.SubscriptionEventOrdering.class);
    private final SubscriptionEntitlementListener listener =
            new SubscriptionEntitlementListener(entitlementService, revocationService, ordering);

    @org.junit.jupiter.api.BeforeEach
    void acceptEventsByDefault() {
        when(ordering.acceptAndRun(any(), any(), any())).thenAnswer(invocation -> {
            Runnable action = invocation.getArgument(2, Runnable.class);
            action.run();
            return true;
        });
    }

    @Test
    void staleEventIsDropped() {
        org.mockito.Mockito.doReturn(false).when(ordering).acceptAndRun(any(), any(), any());
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("tenantId", UUID.randomUUID().toString());
        data.put("customerId", UUID.randomUUID().toString());
        data.put("subscriptionId", UUID.randomUUID().toString());
        data.put("planId", UUID.randomUUID().toString());
        data.put("currentPeriodStart", Instant.now().toString());
        data.put("currentPeriodEnd", Instant.now().plusSeconds(3600).toString());

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_CREATED, data));

        verifyNoInteractions(entitlementService);
    }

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
    void acknowledgesDuplicateEventWhenEntitlementRowExists() {
        UUID subscriptionId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        when(entitlementService.grantForSubscription(any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("唯一约束冲突"));
        when(entitlementService.existsForSubscription(eq(subscriptionId), eq(start)))
                .thenReturn(true);

        assertDoesNotThrow(() -> listener.onMessage(
                message(SubscriptionEntitlementListener.EVENT_CREATED, grantData(subscriptionId, start))));
    }

    @Test
    void rethrowsWhenConstraintIsNotTheDuplicateRow() {
        UUID subscriptionId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        when(entitlementService.grantForSubscription(any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("其他约束冲突"));
        when(entitlementService.existsForSubscription(eq(subscriptionId), eq(start)))
                .thenReturn(false);

        assertThrows(DataIntegrityViolationException.class, () -> listener.onMessage(
                message(SubscriptionEntitlementListener.EVENT_CREATED, grantData(subscriptionId, start))));
    }

    private static Map<String, Object> grantData(UUID subscriptionId, Instant start) {
        Instant end = start.plusSeconds(30 * 86_400);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantId", UUID.randomUUID().toString());
        data.put("customerId", UUID.randomUUID().toString());
        data.put("subscriptionId", subscriptionId.toString());
        data.put("planId", UUID.randomUUID().toString());
        data.put("currentPeriodStart", start.toString());
        data.put("currentPeriodEnd", end.toString());
        return data;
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
    void rejectsTerminationEventWithoutSubscriptionId() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customerId", UUID.randomUUID().toString());

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.onMessage(
                message(SubscriptionEntitlementListener.EVENT_CANCELED, data)));

        verifyNoInteractions(revocationService);
    }

    @Test
    void doesNotRevokeWholeCustomerEvenIfOnlyCustomerIdPresent() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customerId", UUID.randomUUID().toString());

        assertThrows(AmqpRejectAndDontRequeueException.class, () -> listener.onMessage(
                message(SubscriptionEntitlementListener.EVENT_EXPIRED, data)));

        verifyNoInteractions(revocationService);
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
        data.put("detail", "fromPause;pausedSeconds=3600"
                + ";periodStartBeforePause=" + start.minusSeconds(3600));

        listener.onMessage(message(SubscriptionEntitlementListener.EVENT_RESUMED, data));

        verify(entitlementService).resumeForSubscription(
                tenantId, customerId, subscriptionId, planId, start, end,
                start.minusSeconds(3600));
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
