package com.barezen.saas.common.messaging.consumer;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.rabbitmq.client.Channel;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;

class ManualAckEventConsumerTest {

    @Test
    void acknowledgesAfterSuccessfulHandling() throws Exception {
        Channel channel = mock(Channel.class);
        AtomicBoolean handled = new AtomicBoolean();

        ManualAckEventConsumer.consume(message(envelope()), channel, 7L, "测试",
                ignored -> handled.set(true));

        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicReject(anyLong(), anyBoolean());
    }

    @Test
    void rejectsMalformedEventWithoutRetry() throws Exception {
        Channel channel = mock(Channel.class);

        ManualAckEventConsumer.consume(
                new Message("not-json".getBytes(StandardCharsets.UTF_8)),
                channel, 9L, "测试", ignored -> {
                    throw new AssertionError("格式错误时不应调用业务");
                });

        verify(channel).basicReject(9L, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    private static Message message(EventEnvelope envelope) {
        return new Message(EnvelopeCodec.encode(envelope));
    }

    private static EventEnvelope envelope() {
        return new EventEnvelope(UUID.randomUUID(), "payment.intent.succeeded", 1,
                Instant.now(), "barezen-test", null, null, null, null, null, Map.of());
    }
}
