package com.barezen.saas.subscription.messaging;

import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 订阅事件发布。
 *
 * <p>事件在事务提交后发送，发布失败只记录日志，不回滚订阅状态。</p>
 */
@Component
public class SubscriptionEventPublisher {

    public static final String EVENT_CREATED = "subscription.subscription.created";
    public static final String EVENT_CANCELED = "subscription.subscription.canceled";
    public static final String EVENT_CANCEL_SCHEDULED = "subscription.subscription.cancel_scheduled";
    public static final String EVENT_RESUMED = "subscription.subscription.resumed";
    public static final String EVENT_PAST_DUE = "subscription.subscription.past_due";

    private static final Logger log = LoggerFactory.getLogger(SubscriptionEventPublisher.class);
    private static final String PRODUCER = "barezen-subscription-service";
    private static final String AGGREGATE_TYPE = "subscription";

    private final RabbitTemplate rabbitTemplate;
    private final boolean eventsEnabled;

    public SubscriptionEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${barezen.subscription.events-enabled:true}") boolean eventsEnabled) {
        this.rabbitTemplate = rabbitTemplate;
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
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send(envelope);
                        }
                    });
        } else {
            send(envelope);
        }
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
        if (detail != null) {
            data.put("detail", detail);
        }

        return new EventEnvelope(UUID.randomUUID(), eventType, 1, Instant.now(), PRODUCER,
                subscription.getTenantId().toString(), AGGREGATE_TYPE,
                subscription.getId().toString(), null, null, data);
    }

    private void send(EventEnvelope envelope) {
        try {
            rabbitTemplate.convertAndSend(TopologyNames.EVENTS_EXCHANGE, envelope.eventType(),
                    EventMessages.toMessage(envelope));
        } catch (RuntimeException exception) {
            log.error("订阅事件发布失败: eventId={}, eventType={}", envelope.eventId(),
                    envelope.eventType(), exception);
        }
    }
}