package com.barezen.saas.gateway.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 管理接口响应解析。
 *
 * <p>只保留 barezen. 前缀队列，消息数取 ready 与 unacknowledged 之和，.dlq 后缀标记死信。</p>
 */
class QueueDepthProbeTest {

    private static QueueDepthProbe probe(String managementUrl, String username) {
        return new QueueDepthProbe(null, managementUrl, "%2F", username, "secret");
    }

    @Test
    void filtersBusinessQueuesAndMarksDeadLetters() {
        String body = """
                [
                  {"name":"barezen.subscription-events","messages_ready":3,
                   "messages_unacknowledged":2,"consumers":1},
                  {"name":"barezen.subscription-events.dlq","messages_ready":7,
                   "messages_unacknowledged":0,"consumers":0},
                  {"name":"other.exchange.queue","messages_ready":9,
                   "messages_unacknowledged":0,"consumers":0}
                ]
                """;
        QueueDepthProbe.QueueSnapshot snapshot = probe("http://rabbitmq:15672", "barezen")
                .parse(body);

        assertTrue(snapshot.available());
        List<com.barezen.saas.contracts.api.platform.QueueDepthItem> items = snapshot.queues();
        assertEquals(2, items.size());
        assertEquals("barezen.subscription-events", items.get(0).queue());
        assertEquals(5, items.get(0).messages());
        assertEquals(1, items.get(0).consumers());
        assertFalse(items.get(0).deadLetter());
        assertEquals("barezen.subscription-events.dlq", items.get(1).queue());
        assertEquals(7, items.get(1).messages());
        assertTrue(items.get(1).deadLetter());
    }

    @Test
    void sortsQueuesByName() {
        String body = """
                [
                  {"name":"barezen.z","messages_ready":0,"messages_unacknowledged":0,"consumers":0},
                  {"name":"barezen.a","messages_ready":0,"messages_unacknowledged":0,"consumers":0}
                ]
                """;
        QueueDepthProbe.QueueSnapshot snapshot = probe("http://rabbitmq:15672", "barezen")
                .parse(body);
        assertEquals("barezen.a", snapshot.queues().get(0).queue());
        assertEquals("barezen.z", snapshot.queues().get(1).queue());
    }

    @Test
    void unconfiguredProbeReturnsUnavailable() {
        QueueDepthProbe.QueueSnapshot snapshot = probe("", "").probe().block();
        assertFalse(snapshot.available());
        assertTrue(snapshot.queues().isEmpty());
    }
}
