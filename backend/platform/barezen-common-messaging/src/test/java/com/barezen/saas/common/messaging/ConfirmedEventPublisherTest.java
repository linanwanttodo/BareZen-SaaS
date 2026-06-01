package com.barezen.saas.common.messaging;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;

/**
 * 发布确认结果校验。
 */
class ConfirmedEventPublisherTest {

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

        assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.awaitDelivered(data));
    }

    @Test
    void nackFails() {
        CorrelationData data = new CorrelationData("event-3");
        data.getFuture().complete(new CorrelationData.Confirm(false, "nack"));

        assertThrows(IllegalStateException.class,
                () -> ConfirmedEventPublisher.awaitDelivered(data));
    }
}
