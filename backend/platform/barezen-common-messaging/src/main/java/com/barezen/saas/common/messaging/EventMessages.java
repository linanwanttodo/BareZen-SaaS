package com.barezen.saas.common.messaging;

import com.barezen.saas.contracts.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

/**
 * 事件消息构造。
 *
 * <p>消息使用持久化投递模式 {@code delivery_mode=2}，并携带事件标识头。
 * 失败现场不在消息头里另造失败字段：消费重试耗尽经 {@code basicReject} 进入死信队列后，
 * broker 自动追加的 {@code x-death}（来源队列、exchange、路由键、原因、次数、时间）
 * 与发布时写入的 {@code x-event-id}、{@code x-event-type}、{@code x-trace-id}
 * 已足够定位与重放，见 docs/EVENTS.md。</p>
 */
public final class EventMessages {

    /** 事件标识头。 */
    public static final String HEADER_EVENT_ID = "x-event-id";

    /** 事件类型头。 */
    public static final String HEADER_EVENT_TYPE = "x-event-type";

    /** 链路追踪 ID 头。 */
    public static final String HEADER_TRACE_ID = "x-trace-id";

    private EventMessages() {
    }

    /**
     * 把 Envelope 转换为持久化消息。
     */
    public static Message toMessage(EventEnvelope envelope) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setContentEncoding(StandardCharsets.UTF_8.name());
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setHeader(HEADER_EVENT_ID, envelope.eventId().toString());
        properties.setHeader(HEADER_EVENT_TYPE, envelope.eventType());
        if (envelope.traceId() != null) {
            properties.setHeader(HEADER_TRACE_ID, envelope.traceId());
        }
        return new Message(EnvelopeCodec.encode(envelope), properties);
    }
}
