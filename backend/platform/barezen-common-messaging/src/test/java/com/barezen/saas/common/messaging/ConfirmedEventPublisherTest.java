package com.barezen.saas.common.messaging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/**
 * 发布确认结果校验。
 */
class ConfirmedEventPublisherTest {

    private static final EventEnvelope ENVELOPE = new EventEnvelope(
            UUID.fromString("0193f4c2-7a1e-7c3b-9d2f-1a2b3c4d5e6f"),
            EventTypes.PAYMENT_INTENT_SUCCEEDED,
            1,
            Instant.parse("2026-11-27T08:00:00Z"),
            "barezen-payment-service",
            "tenant-1",
            "payment_order",
            "order-1",
            "4bf92f3577b34da6a3ce929d0e0e4736",
            "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
            Map.of("amount", 1000));

    @Test
    void ackWithoutReturnedPasses() {
        CorrelationData data = new CorrelationData("event-1");
        data.getFuture().complete(new CorrelationData.Confirm(true, null));

        assertDoesNotThrow(() -> ConfirmedEventPublisher.awaitDelivered(data));
    }

    @Test
    void returnedMessageFails() {
        CorrelationData data = new CorrelationData("event-2");
        data.setReturned(new ReturnedMessage(new Message(new byte[0]), 312,
                "NO_ROUTE", "barezen.events", "payment.refund.succeeded"));
        data.getFuture().complete(new CorrelationData.Confirm(true, null));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.awaitDelivered(data));
        assertEquals("事件不可路由，broker 已退回", exception.getMessage());
    }

    @Test
    void nackFails() {
        CorrelationData data = new CorrelationData("event-3");
        data.getFuture().complete(new CorrelationData.Confirm(false, "nack"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.awaitDelivered(data));
        assertEquals("broker 未确认事件", exception.getMessage());
    }

    @Test
    void missingConfirmFails() {
        CorrelationData data = new CorrelationData("event-4");
        data.getFuture().complete(null);

        assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.awaitDelivered(data));
    }

    @Test
    void publishSendsToEventsExchangeAndSucceedsOnAck() {
        RabbitTemplate rabbitTemplate = templateCompleting(correlation ->
                correlation.getFuture().complete(new CorrelationData.Confirm(true, null)));

        assertDoesNotThrow(() -> ConfirmedEventPublisher.publish(rabbitTemplate, ENVELOPE));

        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).convertAndSend(eq(TopologyNames.EVENTS_EXCHANGE),
                eq(EventTypes.PAYMENT_INTENT_SUCCEEDED), messageCaptor.capture(),
                any(CorrelationData.class));
        assertEquals(ENVELOPE, EnvelopeCodec.decode(messageCaptor.getValue().getBody()));
    }

    @Test
    void publishFailsWhenAckButReturned() {
        RabbitTemplate rabbitTemplate = templateCompleting(correlation -> {
            correlation.setReturned(new ReturnedMessage(new Message(new byte[0]), 312,
                    "NO_ROUTE", "barezen.events", EventTypes.PAYMENT_INTENT_SUCCEEDED));
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
        });

        assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.publish(rabbitTemplate, ENVELOPE));
    }

    @Test
    void publishFailsWhenBrokerNacks() {
        RabbitTemplate rabbitTemplate = templateCompleting(correlation ->
                correlation.getFuture().complete(new CorrelationData.Confirm(false, "nack")));

        assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.publish(rabbitTemplate, ENVELOPE));
    }

    private static RabbitTemplate templateCompleting(Consumer<CorrelationData> completion) {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3, CorrelationData.class);
            completion.accept(correlation);
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(),
                any(Message.class), any(CorrelationData.class));
        return rabbitTemplate;
    }
}
