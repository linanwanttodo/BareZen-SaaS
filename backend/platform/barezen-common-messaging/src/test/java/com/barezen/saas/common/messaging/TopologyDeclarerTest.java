package com.barezen.saas.common.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

class TopologyDeclarerTest {

    @Test
    void eventsExchangeIsDurableTopic() {
        TopicExchange exchange = TopologyDeclarer.eventsExchange();
        assertEquals("barezen.events", exchange.getName());
        assertTrue(exchange.isDurable());
        assertFalse(exchange.isAutoDelete());
    }

    @Test
    void consumerQueueCarriesDeadLetterArguments() {
        Queue queue = TopologyDeclarer.consumerQueue("subscription", "payment-events");

        assertEquals("barezen.subscription.payment-events", queue.getName());
        assertTrue(queue.isDurable());
        assertFalse(queue.isExclusive());
        assertFalse(queue.isAutoDelete());
        assertEquals("barezen.events.dlx", queue.getArguments().get("x-dead-letter-exchange"));
        assertEquals("dlq.subscription.payment-events",
                queue.getArguments().get("x-dead-letter-routing-key"));
    }

    @Test
    void deadLetterQueueHasTtlWithoutDeadLetterLoop() {
        Queue queue = TopologyDeclarer.deadLetterQueue("subscription", "payment-events");

        assertEquals("barezen.subscription.payment-events.dlq", queue.getName());
        assertTrue(queue.isDurable());
        assertEquals(1_209_600_000, queue.getArguments().get("x-message-ttl"));
        // DLQ 不再设置死信交换机，避免循环
        assertNull(queue.getArguments().get("x-dead-letter-exchange"));
    }

    @Test
    void bindingKeysFollowConvention() {
        assertEquals("dlq.subscription.payment-events",
                TopologyNames.deadLetterRoutingKey("subscription", "payment-events"));
        assertEquals("barezen.test.topology-probe",
                TopologyNames.ephemeralTestQueue("topology-probe"));
    }
}
