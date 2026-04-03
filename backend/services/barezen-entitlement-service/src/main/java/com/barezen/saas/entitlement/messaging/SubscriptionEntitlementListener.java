package com.barezen.saas.entitlement.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 订阅创建与续费事件消费者，按套餐功能自动授予权益。
 */
@Component
@ConditionalOnProperty(name = "barezen.entitlement.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class SubscriptionEntitlementListener {

    public static final String EVENT_CREATED = "subscription.subscription.created";
    public static final String EVENT_RENEWED = "subscription.subscription.renewed";

    private static final Logger log = LoggerFactory.getLogger(SubscriptionEntitlementListener.class);

    private final SubscriptionEntitlementService subscriptionEntitlementService;

    public SubscriptionEntitlementListener(
            SubscriptionEntitlementService subscriptionEntitlementService) {
        this.subscriptionEntitlementService = subscriptionEntitlementService;
    }

    @RabbitListener(queues = "#{@subscriptionEntitlementQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("订阅事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        if (!EVENT_CREATED.equals(envelope.eventType())
                && !EVENT_RENEWED.equals(envelope.eventType())) {
            return;
        }
        UUID tenantId = parseUuid(envelope.data().get("tenantId"));
        UUID customerId = parseUuid(envelope.data().get("customerId"));
        UUID planId = parseUuid(envelope.data().get("planId"));
        Instant periodStart = parseInstant(envelope.data().get("currentPeriodStart"));
        Instant periodEnd = parseInstant(envelope.data().get("currentPeriodEnd"));
        if (tenantId == null || customerId == null || planId == null
                || periodStart == null || periodEnd == null) {
            log.warn("订阅事件字段不完整，跳过权益授予: eventId={}", envelope.eventId());
            return;
        }
        try {
            subscriptionEntitlementService.grantForSubscription(
                    tenantId, customerId, planId, periodStart, periodEnd);
        } catch (RuntimeException exception) {
            log.error("订阅权益授予失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }

    private static UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static Instant parseInstant(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value.toString());
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
