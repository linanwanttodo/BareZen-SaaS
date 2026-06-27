package com.barezen.saas.common.messaging;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EnvelopeCodecTest {

    private static final Instant NOW = Instant.parse("2026-11-27T08:00:00Z");
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String TRACE_PARENT = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    @Test
    void roundTripKeepsAllFields() {
        EventEnvelope envelope = new EventEnvelope(
                UUID.fromString("0193f4c2-7a1e-7c3b-9d2f-1a2b3c4d5e6f"),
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

        EventEnvelope decoded = EnvelopeCodec.decode(EnvelopeCodec.encode(envelope));

        assertEquals(envelope, decoded);
    }

    @Test
    void writesSnakeCaseFieldNames() {
        EventEnvelope envelope = new EventEnvelope(
                UUID.randomUUID(), EventTypes.SUBSCRIPTION_CREATED, 1, NOW,
                "barezen-billing-service", null, null, null, null, null, Map.of());

        String json = new String(EnvelopeCodec.encode(envelope), StandardCharsets.UTF_8);

        assertTrue(json.contains("\"event_id\""));
        assertTrue(json.contains("\"event_type\""));
        assertTrue(json.contains("\"event_version\""));
        assertTrue(json.contains("\"occurred_at\""));
    }

    @Test
    void rejectsGarbagePayload() {
        assertThrows(EventContractException.class,
                () -> EnvelopeCodec.decode("not-json".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectInvalidEnvelopeOnDecode() {
        // event_version 非法，紧凑构造器在反序列化时抛契约异常
        String json = "{\"eventId\":\"0193f4c2-7a1e-7c3b-9d2f-1a2b3c4d5e6f\","
                + "\"eventType\":\"payment.intent.succeeded\",\"eventVersion\":0,"
                + "\"occurredAt\":\"2026-11-27T08:00:00Z\",\"producer\":\"barezen-payment-service\","
                + "\"data\":{}}";
        assertThrows(EventContractException.class,
                () -> EnvelopeCodec.decode(json.getBytes(StandardCharsets.UTF_8)));
    }
}
