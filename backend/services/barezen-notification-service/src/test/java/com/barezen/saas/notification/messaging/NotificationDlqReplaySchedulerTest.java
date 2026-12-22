package com.barezen.saas.notification.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Envelope;
import com.rabbitmq.client.GetResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/**
 * 通知死信重放单条处理：按事件类型重发、超过上限轮转、缺失路由键轮转与 DLQ 深度指标。
 */
class NotificationDlqReplaySchedulerTest {

    private static final String PURPOSE = "payment-succeeded";
    private static final String DLQ = TopologyNames.deadLetterQueue("notification-service", PURPOSE);
    private static final String DLQ_KEY =
            TopologyNames.deadLetterRoutingKey("notification-service", PURPOSE);

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final RabbitAdmin rabbitAdmin = mock(RabbitAdmin.class);
    private final DatabaseTaskLock taskLock = mock(DatabaseTaskLock.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

    private NotificationDlqReplayScheduler scheduler(int maxDeaths) {
        return new NotificationDlqReplayScheduler(rabbitTemplate, rabbitAdmin, taskLock,
                meterRegistry, maxDeaths);
    }

    @Test
    void republishesDeadLetterToEventsExchangeByEventType() throws Exception {
        Channel channel = mock(Channel.class);
        byte[] body = "{\"event_id\":\"e1\"}".getBytes(StandardCharsets.UTF_8);
        AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                .headers(Map.of(
                        EventMessages.HEADER_EVENT_TYPE, "payment.intent.succeeded",
                        "x-death", List.of(Map.of("count", 2L))))
                .build();
        when(channel.basicGet(DLQ, false)).thenReturn(new GetResponse(
                new Envelope(42L, false, "barezen.events", "payment.intent.succeeded"),
                props, body, 0));

        NotificationDlqReplayScheduler.ReplayOutcome outcome =
                scheduler(24).replayOne(channel, DLQ, DLQ_KEY);

        assertEquals(NotificationDlqReplayScheduler.ReplayOutcome.REPLAYED, outcome);
        verify(channel).basicPublish(TopologyNames.EVENTS_EXCHANGE,
                "payment.intent.succeeded", props, body);
        verify(channel).basicAck(42L, false);
    }

    @Test
    void skipsAndRotatesMessageAtMaxDeaths() throws Exception {
        Channel channel = mock(Channel.class);
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                .headers(Map.of(
                        EventMessages.HEADER_EVENT_TYPE, "payment.intent.succeeded",
                        "x-death", List.of(Map.of("count", 24L))))
                .build();
        when(channel.basicGet(DLQ, false)).thenReturn(new GetResponse(
                new Envelope(43L, false, "barezen.events", "payment.intent.succeeded"),
                props, body, 0));

        NotificationDlqReplayScheduler.ReplayOutcome outcome =
                scheduler(24).replayOne(channel, DLQ, DLQ_KEY);

        assertEquals(NotificationDlqReplayScheduler.ReplayOutcome.SKIPPED, outcome);
        verify(channel).basicPublish(TopologyNames.DLX_EXCHANGE, DLQ_KEY, props, body);
        verify(channel, never()).basicPublish(eq(TopologyNames.EVENTS_EXCHANGE),
                any(String.class), any(AMQP.BasicProperties.class), any(byte[].class));
        verify(channel).basicAck(43L, false);
    }

    @Test
    void fallsBackToXDeathRoutingKeyWhenEventTypeHeaderMissing() throws Exception {
        Channel channel = mock(Channel.class);
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                .headers(Map.of("x-death", List.of(Map.of(
                        "count", 1L,
                        "routing-keys", List.of("payment.refund.succeeded")))))
                .build();
        when(channel.basicGet(DLQ, false)).thenReturn(new GetResponse(
                new Envelope(44L, false, "barezen.events", "payment.refund.succeeded"),
                props, body, 0));

        NotificationDlqReplayScheduler.ReplayOutcome outcome =
                scheduler(24).replayOne(channel, DLQ, DLQ_KEY);

        assertEquals(NotificationDlqReplayScheduler.ReplayOutcome.REPLAYED, outcome);
        verify(channel).basicPublish(TopologyNames.EVENTS_EXCHANGE,
                "payment.refund.succeeded", props, body);
    }

    @Test
    void rotatesMessageWithoutRoutingKey() throws Exception {
        Channel channel = mock(Channel.class);
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                .headers(Map.of("x-death", List.of(Map.of("count", 1L))))
                .build();
        when(channel.basicGet(DLQ, false)).thenReturn(new GetResponse(
                new Envelope(45L, false, "", ""), props, body, 0));

        NotificationDlqReplayScheduler.ReplayOutcome outcome =
                scheduler(24).replayOne(channel, DLQ, DLQ_KEY);

        assertEquals(NotificationDlqReplayScheduler.ReplayOutcome.SKIPPED, outcome);
        verify(channel).basicPublish(TopologyNames.DLX_EXCHANGE, DLQ_KEY, props, body);
        verify(channel).basicAck(45L, false);
    }

    @Test
    void emptyQueueReturnsEmptyOutcome() throws Exception {
        Channel channel = mock(Channel.class);
        when(channel.basicGet(DLQ, false)).thenReturn(null);

        NotificationDlqReplayScheduler.ReplayOutcome outcome =
                scheduler(24).replayOne(channel, DLQ, DLQ_KEY);

        assertEquals(NotificationDlqReplayScheduler.ReplayOutcome.EMPTY, outcome);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    void reportsDlqDepthGauge() {
        when(rabbitAdmin.getQueueInfo(DLQ)).thenReturn(new QueueInformation(DLQ, 3, 1));
        scheduler(24);

        assertEquals(3.0, meterRegistry.get("barezen.notification.dlq.messages")
                .tag("queue", DLQ).gauge().value(), 0.001);
    }

    @Test
    void reportsZeroWhenQueueMissing() {
        when(rabbitAdmin.getQueueInfo(DLQ)).thenReturn(null);
        scheduler(24);

        assertEquals(0.0, meterRegistry.get("barezen.notification.dlq.messages")
                .tag("queue", DLQ).gauge().value(), 0.001);
    }
}
