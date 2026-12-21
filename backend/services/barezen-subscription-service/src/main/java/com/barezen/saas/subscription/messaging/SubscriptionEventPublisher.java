package com.barezen.saas.subscription.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.subscription.outbox.OutboxEventEntity;
import com.barezen.saas.subscription.outbox.OutboxEventRepository;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 订阅事件发布。
 *
 * <p>事件与订阅状态在同一事务内写入 Outbox，由调度器可靠投递。</p>
 */
@Component
public class SubscriptionEventPublisher {

    public static final String EVENT_CREATED = EventTypes.SUBSCRIPTION_CREATED;
    public static final String EVENT_CANCELED = EventTypes.SUBSCRIPTION_CANCELED;
    public static final String EVENT_CANCEL_SCHEDULED = EventTypes.SUBSCRIPTION_CANCEL_SCHEDULED;
    public static final String EVENT_RESUMED = EventTypes.SUBSCRIPTION_RESUMED;
    public static final String EVENT_RENEWED = EventTypes.SUBSCRIPTION_RENEWED;
    public static final String EVENT_PAST_DUE = EventTypes.SUBSCRIPTION_PAST_DUE;
    public static final String EVENT_PAUSED = EventTypes.SUBSCRIPTION_PAUSED;
    public static final String EVENT_EXPIRED = EventTypes.SUBSCRIPTION_EXPIRED;

    private static final String PRODUCER = "barezen-subscription-service";
    private static final String AGGREGATE_TYPE = "subscription";

    private final OutboxEventRepository outboxEventRepository;
    private final boolean eventsEnabled;

    public SubscriptionEventPublisher(OutboxEventRepository outboxEventRepository,
                                      @Value("${barezen.subscription.events-enabled:true}")
                                      boolean eventsEnabled) {
        this.outboxEventRepository = outboxEventRepository;
        this.eventsEnabled = eventsEnabled;
    }

    /**
     * 发布订阅事件。关闭事件开关时直接返回，便于本地与测试脱离 RabbitMQ。
     */
    public void publish(String eventType, SubscriptionEntity subscription, String detail) {
        if (!eventsEnabled) {
            return;
        }
        EventEnvelope envelope = buildEnvelope(eventType, subscription, detail);
        OutboxEventEntity event = new OutboxEventEntity();
        event.setId(UUID.randomUUID());
        event.setEventId(envelope.eventId());
        event.setEventType(envelope.eventType());
        event.setPayload(new String(EnvelopeCodec.encode(envelope), StandardCharsets.UTF_8));
        event.setAttempts(0);
        event.setNextAttemptAt(Instant.now());
        event.setCreatedAt(Instant.now());
        outboxEventRepository.save(event);
    }

    private static EventEnvelope buildEnvelope(String eventType, SubscriptionEntity subscription,
                                               String detail) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("subscriptionId", subscription.getId().toString());
        data.put("tenantId", subscription.getTenantId().toString());
        data.put("customerId", subscription.getCustomerId().toString());
        data.put("planId", subscription.getPlanId().toString());
        data.put("priceId", subscription.getPriceId().toString());
        data.put("status", subscription.getStatus().name());
        data.put("currentPeriodStart", String.valueOf(subscription.getCurrentPeriodStart()));
        data.put("currentPeriodEnd", String.valueOf(subscription.getCurrentPeriodEnd()));
        // 事件顺序令牌：消费端丢弃比已处理时间更旧的事件
        data.put("updatedAt", String.valueOf(subscription.getUpdatedAt()));
        if (detail != null) {
            data.put("detail", detail);
        }

        return new EventEnvelope(UUID.randomUUID(), eventType, 1, Instant.now(), PRODUCER,
                subscription.getTenantId().toString(), AGGREGATE_TYPE,
                subscription.getId().toString(), null, null, data);
    }
}
