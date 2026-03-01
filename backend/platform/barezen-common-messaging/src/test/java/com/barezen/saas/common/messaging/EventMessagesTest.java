package com.barezen.saas.common.messaging;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventMessagesTest {

    private static EventEnvelope envelope() {
        return new EventEnvelope(
                UUID.fromString("0193f4c2-7a1e-7c3b-9d2f-1a2b3c4d5e6f"),
                EventTypes.PAYMENT_ORDER_SUCCEEDED,
                1,
                Instant.parse("2026-11-27T08:00:00Z"),
                "barezen-payment-service",
                "tenant-1",
                "payment_order",
                "order-1",
                "4bf92f3577b34da6a3ce929d0e0e4736",
                "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
                Map.of("amount", 1000));
    }

    @Test
    void buildsPersistentMessageWithEventHeaders() {
        Message message = EventMessages.toMessage(envelope());

        assertEquals(MessageDeliveryMode.PERSISTENT, message.getMessageProperties().getDeliveryMode());
        assertEquals(MessageProperties.CONTENT_TYPE_JSON, message.getMessageProperties().getContentType());
        assertEquals("0193f4c2-7a1e-7c3b-9d2f-1a2b3c4d5e6f",
                message.getMessageProperties().getHeader(EventMessages.HEADER_EVENT_ID));
        assertEquals("payment.order.succeeded",
                message.getMessageProperties().getHeader(EventMessages.HEADER_EVENT_TYPE));
        assertEquals("4bf92f3577b34da6a3ce929d0e0e4736",
                message.getMessageProperties().getHeader(EventMessages.HEADER_TRACE_ID));
    }

    @Test
    void messageBodyDecodesBackToEnvelope() {
        Message message = EventMessages.toMessage(envelope());

        EventEnvelope decoded = EnvelopeCodec.decode(message.getBody());

        assertEquals(envelope(), decoded);
    }

    @Test
    void truncatesFailureMessageTo512Characters() {
        String longMessage = "x".repeat(600);

        String truncated = EventMessages.truncate(longMessage);

        assertEquals(512, truncated.length());
        assertEquals("", EventMessages.truncate(null));
    }

    @Test
    void appliesFailureHeaders() {
        MessageProperties properties = new MessageProperties();

        EventMessages.applyFailureHeaders(properties, "CONTRACT_MISMATCH",
                "事件类型不匹配", "2026-11-27T08:00:00Z", "barezen-notification-service");

        assertEquals("CONTRACT_MISMATCH",
                properties.getHeader(EventMessages.HEADER_FAILURE_CODE));
        assertEquals("事件类型不匹配",
                properties.getHeader(EventMessages.HEADER_FAILURE_MESSAGE));
        assertEquals("barezen-notification-service",
                properties.getHeader(EventMessages.HEADER_SERVICE));
        assertFalse(properties.getHeaders().containsKey(EventMessages.HEADER_RETRY_COUNT));
        assertTrue(properties.getHeaders().containsKey(EventMessages.HEADER_FAILED_AT));
    }
}
