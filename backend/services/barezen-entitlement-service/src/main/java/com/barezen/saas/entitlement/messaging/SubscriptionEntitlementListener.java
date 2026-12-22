package com.barezen.saas.entitlement.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 订阅创建与续费事件消费者，按套餐功能自动授予权益。
 */
@Component
@ConditionalOnProperty(name = "barezen.entitlement.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class SubscriptionEntitlementListener {

    public static final String EVENT_CREATED = EventTypes.SUBSCRIPTION_CREATED;
    public static final String EVENT_RENEWED = EventTypes.SUBSCRIPTION_RENEWED;
    public static final String EVENT_RESUMED = EventTypes.SUBSCRIPTION_RESUMED;
    public static final String EVENT_CANCELED = EventTypes.SUBSCRIPTION_CANCELED;
    public static final String EVENT_EXPIRED = EventTypes.SUBSCRIPTION_EXPIRED;
    public static final String EVENT_PAUSED = EventTypes.SUBSCRIPTION_PAUSED;

    private static final Logger log = LoggerFactory.getLogger(SubscriptionEntitlementListener.class);

    private final SubscriptionEntitlementService subscriptionEntitlementService;
    private final com.barezen.saas.entitlement.service.RefundRevocationService revocationService;
    private final SubscriptionEventOrdering eventOrdering;

    public SubscriptionEntitlementListener(
            SubscriptionEntitlementService subscriptionEntitlementService,
            com.barezen.saas.entitlement.service.RefundRevocationService revocationService,
            SubscriptionEventOrdering eventOrdering) {
        this.subscriptionEntitlementService = subscriptionEntitlementService;
        this.revocationService = revocationService;
        this.eventOrdering = eventOrdering;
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
        String eventType = envelope.eventType();
        // 顺序控制：比已处理事件更旧的事件直接丢弃，避免迟到的 CREATED 复活已终止订阅。
        // 游标推进与业务处理在同一事务内完成，业务失败时游标回滚，重试仍会被接受。
        UUID orderingSubscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        Instant eventUpdatedAt = parseInstant(envelope.data().get("updatedAt"));
        if (EVENT_CANCELED.equals(eventType)
                || EVENT_EXPIRED.equals(eventType)
                || EVENT_PAUSED.equals(eventType)) {
            UUID subscriptionId = orderingSubscriptionId;
            if (subscriptionId == null) {
                // 终止事件的撤销范围必须精确到订阅：按客户全量撤销会把该客户无关
                // 订阅的权益一并清掉。缺 subscriptionId 按消息缺陷处理，进死信告警，
                // 不做全量撤销。
                log.error("订阅终止事件缺少 subscriptionId，转入死信队列: eventId={}",
                        envelope.eventId());
                throw new AmqpRejectAndDontRequeueException("订阅终止事件缺少 subscriptionId");
            }
            try {
                boolean accepted = eventOrdering.acceptAndRun(orderingSubscriptionId,
                        eventUpdatedAt,
                        () -> revocationService.revokeActiveEntitlementsBySubscription(
                                subscriptionId));
                if (!accepted) {
                    log.info("丢弃过期的订阅事件: eventId={}, subscriptionId={}",
                            envelope.eventId(), orderingSubscriptionId);
                }
            } catch (RuntimeException exception) {
                log.error("订阅权益撤销失败: eventId={}", envelope.eventId(), exception);
                throw exception;
            }
            return;
        }
        if (!EVENT_CREATED.equals(eventType)
                && !EVENT_RENEWED.equals(eventType)
                && !EVENT_RESUMED.equals(eventType)) {
            return;
        }
        UUID tenantId = parseUuid(envelope.data().get("tenantId"));
        UUID customerId = parseUuid(envelope.data().get("customerId"));
        UUID subscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        UUID planId = parseUuid(envelope.data().get("planId"));
        Instant periodStart = parseInstant(envelope.data().get("currentPeriodStart"));
        Instant periodEnd = parseInstant(envelope.data().get("currentPeriodEnd"));
        if (tenantId == null || customerId == null || subscriptionId == null
                || planId == null || periodStart == null || periodEnd == null) {
            log.warn("订阅事件字段不完整，跳过权益授予: eventId={}", envelope.eventId());
            return;
        }
        boolean fromPause = EVENT_RESUMED.equals(eventType)
                && String.valueOf(envelope.data().get("detail")).contains("fromPause");
        Instant pauseAnchor = parseInstant(
                detailValue(envelope.data().get("detail"), "periodStartBeforePause"));
        Instant prePausePeriodStart = pauseAnchor == null ? periodStart : pauseAnchor;
        try {
            boolean accepted = eventOrdering.acceptAndRun(orderingSubscriptionId, eventUpdatedAt,
                    () -> {
                        if (fromPause) {
                            subscriptionEntitlementService.resumeForSubscription(
                                    tenantId, customerId, subscriptionId, planId, periodStart,
                                    periodEnd, prePausePeriodStart);
                        } else {
                            subscriptionEntitlementService.grantForSubscription(
                                    tenantId, customerId, subscriptionId, planId, periodStart,
                                    periodEnd);
                        }
                    });
            if (!accepted) {
                log.info("丢弃过期的订阅事件: eventId={}, subscriptionId={}",
                        envelope.eventId(), orderingSubscriptionId);
            }
        } catch (DataIntegrityViolationException exception) {
            if (isDuplicateGrant(subscriptionId, periodStart, envelope)) {
                eventOrdering.markProcessed(orderingSubscriptionId, eventUpdatedAt);
                log.info("重复投递的订阅事件按幂等成功处理: eventId={}", envelope.eventId());
                return;
            }
            log.error("订阅权益授予遇到非幂等约束冲突: eventId={}",
                    envelope.eventId(), exception);
            throw exception;
        } catch (RuntimeException exception) {
            log.error("订阅权益授予失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }

    /**
     * 唯一约束冲突后回查同周期权益行；回查本身失败时保守判为不重复，让事件重试进死信。
     */
    private boolean isDuplicateGrant(UUID subscriptionId, Instant periodStart,
                                     EventEnvelope envelope) {
        try {
            return subscriptionEntitlementService.existsForSubscription(subscriptionId, periodStart);
        } catch (RuntimeException exception) {
            log.warn("重复投递回查失败，按非幂等冲突处理: eventId={}", envelope.eventId(), exception);
            return false;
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

    /**
     * 从 detail 串里取 key=value 项的值；缺失或为空返回 null。
     */
    private static String detailValue(Object detail, String key) {
        String text = detail == null ? "" : detail.toString();
        for (String part : text.split(";")) {
            String item = part.trim();
            if (item.startsWith(key + "=")) {
                String value = item.substring(key.length() + 1).trim();
                return value.isEmpty() ? null : value;
            }
        }
        return null;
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
