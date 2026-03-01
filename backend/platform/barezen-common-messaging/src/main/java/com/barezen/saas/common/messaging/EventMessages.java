package com.barezen.saas.common.messaging;

import com.barezen.saas.contracts.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

/**
 * 事件消息构造。
 *
 * <p>消息使用持久化投递模式 {@code delivery_mode=2}，并携带事件标识头，
 * 便于 DLQ 失败记录与幂等判断。</p>
 */
public final class EventMessages {

    /** 事件标识头。 */
    public static final String HEADER_EVENT_ID = "x-event-id";

    /** 事件类型头。 */
    public static final String HEADER_EVENT_TYPE = "x-event-type";

    /** 重试次数头。 */
    public static final String HEADER_RETRY_COUNT = "x-retry-count";

    /** 失败码头。 */
    public static final String HEADER_FAILURE_CODE = "x-failure-code";

    /** 失败信息头，最长 512 字符。 */
    public static final String HEADER_FAILURE_MESSAGE = "x-failure-message";

    /** 失败时间头。 */
    public static final String HEADER_FAILED_AT = "x-failed-at";

    /** 失败服务头。 */
    public static final String HEADER_SERVICE = "x-service";

    /** 链路追踪 ID 头。 */
    public static final String HEADER_TRACE_ID = "x-trace-id";

    /** 失败信息最大长度。 */
    public static final int MAX_FAILURE_MESSAGE_LENGTH = 512;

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

    /**
     * 构造失败记录头，超过 512 字符的失败信息被截断。
     */
    public static void applyFailureHeaders(MessageProperties properties,
                                            String failureCode,
                                            String failureMessage,
                                            String failedAt,
                                            String service) {
        properties.setHeader(HEADER_FAILURE_CODE, failureCode);
        properties.setHeader(HEADER_FAILURE_MESSAGE, truncate(failureMessage));
        properties.setHeader(HEADER_FAILED_AT, failedAt);
        properties.setHeader(HEADER_SERVICE, service);
    }

    /**
     * 截断失败信息到 512 字符。
     */
    public static String truncate(String message) {
        if (message == null) {
            return "";
        }
        if (message.length() <= MAX_FAILURE_MESSAGE_LENGTH) {
            return message;
        }
        return message.substring(0, MAX_FAILURE_MESSAGE_LENGTH);
    }
}
