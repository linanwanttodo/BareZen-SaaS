package com.barezen.saas.contracts.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class EventEnvelopeTest {

    private static final Instant NOW = Instant.parse("2026-11-27T08:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACE_PARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    private static EventEnvelope validEnvelope() {
        return new EventEnvelope(
                UUID.randomUUID(),
                EventTypes.PAYMENT_INTENT_SUCCEEDED,
                1,
                NOW,
                "barezen-payment-service",
                "tenant-1",
                "payment_order",
                "order-1",
                TRACE_ID,
                TRACE_PARENT,
                Map.of("amount", 1000));
    }

    @Test
    void acceptsValidEnvelope() {
        EventEnvelope envelope = validEnvelope();
        assertEquals(EventTypes.PAYMENT_INTENT_SUCCEEDED, envelope.eventType());
        assertEquals(TRACE_ID, envelope.traceId());
    }

    @Test
    void rejectsNonLowercaseEventType() {
        assertThrows(EventContractException.class, () -> new EventEnvelope(
                UUID.randomUUID(), "Payment.Order.Succeeded", 1, NOW,
                "barezen-payment-service", null, null, null, null, null, Map.of()));
    }

    @Test
    void rejectsInvalidVersion() {
        assertThrows(EventContractException.class, () -> new EventEnvelope(
                UUID.randomUUID(), EventTypes.SUBSCRIPTION_CREATED, 0, NOW,
                "barezen-billing-service", null, null, null, null, null, Map.of()));
    }

    @Test
    void rejectsInvalidTraceContext() {
        assertThrows(EventContractException.class, () -> new EventEnvelope(
                UUID.randomUUID(), EventTypes.SUBSCRIPTION_CREATED, 1, NOW,
                "barezen-billing-service", null, null, null, "abc", null, Map.of()));
        assertThrows(EventContractException.class, () -> new EventEnvelope(
                UUID.randomUUID(), EventTypes.SUBSCRIPTION_CREATED, 1, NOW,
                "barezen-billing-service", null, null, null,
                "00000000000000000000000000000000", TRACE_PARENT, Map.of()));
    }

    @Test
    void dataIsDefensivelyCopiedAndImmutable() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("amount", 1000);
        EventEnvelope envelope = new EventEnvelope(
                UUID.randomUUID(), EventTypes.SUBSCRIPTION_CREATED, 1, NOW,
                "barezen-billing-service", null, null, null, null, null, source);
        source.put("amount", 2000);

        assertEquals(1000, envelope.data().get("amount"));
        assertThrows(UnsupportedOperationException.class, () -> envelope.data().put("x", 1));
    }

    @Test
    void allEventTypesFollowRoutingKeyFormat() {
        Pattern pattern =
                Pattern.compile("^[a-z][a-z0-9]*(?:_[a-z0-9]+)*(?:\\.[a-z][a-z0-9]*(?:_[a-z0-9]+)*)+$");
        for (String type : EventTypes.all()) {
            org.junit.jupiter.api.Assertions.assertTrue(pattern.matcher(type).matches(),
                    "事件类型不符合路由键格式: " + type);
        }
    }
}
