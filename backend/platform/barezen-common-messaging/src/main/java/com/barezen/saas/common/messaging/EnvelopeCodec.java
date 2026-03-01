package com.barezen.saas.common.messaging;

import com.barezen.saas.contracts.event.EventEnvelope;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

/**
 * 事件 Envelope 的 JSON 编解码。
 *
 * <p>Envelope 字段名与契约保持蛇形命名（event_id、event_type 等），
 * 使用 Jackson 3 序列化。Instant 按 ISO-8601 输出。</p>
 */
public final class EnvelopeCodec {

    // 事件在网络上使用蛇形字段名，与契约文档保持一致
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .build();

    private EnvelopeCodec() {
    }

    /**
     * 序列化 Envelope 为 UTF-8 字节。
     */
    public static byte[] encode(EventEnvelope envelope) {
        try {
            return MAPPER.writeValueAsBytes(envelope);
        } catch (JacksonException exception) {
            throw new IllegalStateException("事件序列化失败", exception);
        }
    }

    /**
     * 反序列化字节数组为 Envelope，字段不合法时抛出契约异常。
     */
    public static EventEnvelope decode(byte[] payload) {
        try {
            EventEnvelope envelope = MAPPER.readValue(payload, EventEnvelope.class);
            if (envelope == null) {
                throw new com.barezen.saas.contracts.event.EventContractException("事件内容为空");
            }
            return envelope;
        } catch (JacksonException exception) {
            throw new com.barezen.saas.contracts.event.EventContractException("事件反序列化失败");
        }
    }

    /**
     * 暴露只读 ObjectMapper，供测试核对字段命名。
     */
    static ObjectMapper mapper() {
        return MAPPER;
    }
}
