package com.barezen.saas.billing.messaging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.barezen.saas.billing.service.SubscriptionInvoiceCommand;
import com.barezen.saas.billing.service.SubscriptionInvoiceService;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * 订阅账单消费的幂等冲突判定。
 */
class SubscriptionInvoiceListenerTest {

    private static final Instant PERIOD_START = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant PERIOD_END = Instant.parse("2026-12-01T00:00:00Z");

    private SubscriptionInvoiceService service;
    private com.barezen.saas.billing.messaging.SubscriptionEventOrdering ordering;
    private SubscriptionInvoiceListener listener;
    private UUID subscriptionId;

    @BeforeEach
    void setUp() {
        service = mock(SubscriptionInvoiceService.class);
        ordering = mock(com.barezen.saas.billing.messaging.SubscriptionEventOrdering.class);
        when(ordering.acceptAndRun(any(), any(), any())).thenAnswer(invocation -> {
            Runnable action = invocation.getArgument(2, Runnable.class);
            action.run();
            return true;
        });
        listener = new SubscriptionInvoiceListener(service, ordering);
        subscriptionId = UUID.randomUUID();
    }

    @Test
    void staleSubscriptionEventIsDropped() {
        org.mockito.Mockito.doReturn(false).when(ordering).acceptAndRun(any(), any(), any());
        listener.onMessage(message(com.barezen.saas.billing.messaging.SubscriptionInvoiceListener.EVENT_CREATED));

        org.mockito.Mockito.verifyNoInteractions(service);
    }

    @Test
    void acknowledgesDuplicateEventWhenInvoiceAlreadyExists() {
        when(service.createForSubscription(any(SubscriptionInvoiceCommand.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint "
                                + "\"uk_invoices_subscription_period\""));
        when(service.existsForSubscription(subscriptionId, PERIOD_START)).thenReturn(true);

        assertDoesNotThrow(() -> listener.onMessage(message(EventTypes.SUBSCRIPTION_RENEWED)));

        verify(service).existsForSubscription(subscriptionId, PERIOD_START);
    }

    @Test
    void rethrowsWhenConstraintIsNotTheIdempotentIndex() {
        DataIntegrityViolationException conflict = new DataIntegrityViolationException(
                "duplicate key value violates unique constraint \"invoices_number_key\"");
        when(service.createForSubscription(any(SubscriptionInvoiceCommand.class)))
                .thenThrow(conflict);
        when(service.existsForSubscription(subscriptionId, PERIOD_START)).thenReturn(false);

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> listener.onMessage(message(EventTypes.SUBSCRIPTION_CREATED)));

        assertSame(conflict, thrown);
    }

    @Test
    void rethrowsWhenDuplicateCannotBeConfirmed() {
        DataIntegrityViolationException conflict = new DataIntegrityViolationException(
                "duplicate key value violates unique constraint "
                        + "\"uk_invoices_subscription_period\"");
        when(service.createForSubscription(any(SubscriptionInvoiceCommand.class)))
                .thenThrow(conflict);
        when(service.existsForSubscription(subscriptionId, PERIOD_START))
                .thenThrow(new IllegalStateException("数据库不可用"));

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> listener.onMessage(message(EventTypes.SUBSCRIPTION_RENEWED)));

        assertSame(conflict, thrown);
        assertEquals(1, thrown.getSuppressed().length);
    }

    @Test
    void ignoresUnrelatedSubscriptionEvent() {
        assertDoesNotThrow(() -> listener.onMessage(message(EventTypes.SUBSCRIPTION_CANCELED)));

        verifyNoInteractions(service);
    }

    @Test
    void skipsEventWithMissingFields() {
        Message message = new Message(EnvelopeCodec.encode(
                envelope(EventTypes.SUBSCRIPTION_CREATED, Map.of())));

        assertDoesNotThrow(() -> listener.onMessage(message));

        verifyNoInteractions(service);
    }

    private Message message(String eventType) {
        return new Message(EnvelopeCodec.encode(envelope(eventType, data())));
    }

    private Map<String, Object> data() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantId", UUID.randomUUID().toString());
        data.put("customerId", UUID.randomUUID().toString());
        data.put("subscriptionId", subscriptionId.toString());
        data.put("planId", UUID.randomUUID().toString());
        data.put("priceId", UUID.randomUUID().toString());
        data.put("currentPeriodStart", PERIOD_START.toString());
        data.put("currentPeriodEnd", PERIOD_END.toString());
        data.put("status", "ACTIVE");
        return data;
    }

    private static EventEnvelope envelope(String eventType, Map<String, Object> data) {
        return new EventEnvelope(UUID.randomUUID(), eventType, 1,
                Instant.parse("2026-11-01T00:00:00Z"), "barezen-subscription-service",
                "tenant-1", "subscription", "subscription-1", null, null, data);
    }
}
