package com.barezen.saas.contracts.event;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 统一事件 Envelope。
 *
 * <p>所有业务事件共享该结构。约束：</p>
 * <ul>
 *   <li>{@code eventId} 全局唯一，由生产者在发布前生成；</li>
 *   <li>{@code eventType} 与 RabbitMQ Routing Key 一致，全小写、点分隔；</li>
 *   <li>{@code eventVersion} 从 1 开始，只在破坏性变更时递增；</li>
 *   <li>{@code tenantId} 允许为空，但不得由客户端随意伪造；</li>
 *   <li>{@code traceId} 为 32 位小写十六进制，{@code traceParent} 为合法 W3C 字符串；</li>
 *   <li>{@code data} 不包含密码、Token、支付卡号、CVV 和完整个人敏感信息。</li>
 * </ul>
 *
 * <p>生产端在事务提交后发布事件，消费端按事件标识做幂等处理。</p>
 */
public record EventEnvelope(
        UUID eventId,
        String eventType,
        int eventVersion,
        Instant occurredAt,
        String producer,
        String tenantId,
        String aggregateType,
        String aggregateId,
        String traceId,
        String traceParent,
        Map<String, Object> data) {

    private static final Pattern EVENT_TYPE =
            Pattern.compile("^[a-z][a-z0-9]*(?:_[a-z0-9]+)*(?:\\.[a-z][a-z0-9]*(?:_[a-z0-9]+)*)+$");
    private static final Pattern TRACE_ID = Pattern.compile("^[0-9a-f]{32}$");
    private static final Pattern TRACE_PARENT = Pattern.compile("^00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}$");

    public EventEnvelope {
        Objects.requireNonNull(eventId, "eventId");
        if (eventType == null || !EVENT_TYPE.matcher(eventType).matches()) {
            throw new EventContractException("eventType 必须为小写点分隔标识，段内可用下划线，例如 payment.intent.succeeded");
        }
        if (eventVersion < 1) {
            throw new EventContractException("eventVersion 从 1 开始");
        }
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (producer == null || producer.isBlank()) {
            throw new EventContractException("producer 不能为空");
        }
        if (traceId != null && !TRACE_ID.matcher(traceId).matches()) {
            throw new EventContractException("traceId 必须为 32 位小写十六进制");
        }
        if (traceParent != null && !TRACE_PARENT.matcher(traceParent).matches()) {
            throw new EventContractException("traceParent 不符合 W3C Trace Context 格式");
        }
        if (traceId != null && traceParent != null && !traceParent.substring(3, 35).equals(traceId)) {
            throw new EventContractException("traceId 与 traceParent 不一致");
        }
        Objects.requireNonNull(data, "data");
        data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }
}
