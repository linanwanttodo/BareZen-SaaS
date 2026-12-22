package com.barezen.saas.billing.messaging;

import com.barezen.saas.billing.service.SubscriptionInvoiceCommand;
import com.barezen.saas.billing.service.SubscriptionInvoiceService;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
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
 * 订阅账单事件消费者。
 *
 * <p>处理订阅创建与续费事件，按事件周期生成并定稿账单。
 * 其他订阅事件忽略；格式错误进入死信队列，目录不可用时向上抛出保留现场。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.billing.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class SubscriptionInvoiceListener {

    public static final String EVENT_CREATED = EventTypes.SUBSCRIPTION_CREATED;
    public static final String EVENT_RENEWED = EventTypes.SUBSCRIPTION_RENEWED;

    private static final Logger log = LoggerFactory.getLogger(SubscriptionInvoiceListener.class);

    private final SubscriptionInvoiceService subscriptionInvoiceService;

    private final SubscriptionEventOrdering eventOrdering;

    public SubscriptionInvoiceListener(SubscriptionInvoiceService subscriptionInvoiceService,
                                       SubscriptionEventOrdering eventOrdering) {
        this.subscriptionInvoiceService = subscriptionInvoiceService;
        this.eventOrdering = eventOrdering;
    }

    @RabbitListener(queues = "#{@subscriptionInvoiceQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("订阅账单事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        if (!EVENT_CREATED.equals(envelope.eventType())
                && !EVENT_RENEWED.equals(envelope.eventType())) {
            return;
        }
        UUID orderingSubscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        Instant eventUpdatedAt = parseInstant(envelope.data().get("updatedAt"));
        SubscriptionInvoiceCommand command = toCommand(envelope);
        if (command == null) {
            log.warn("订阅事件字段不完整，跳过账单: eventId={}", envelope.eventId());
            return;
        }
        try {
            // 游标推进与账单生成在同一事务内完成：业务失败时游标回滚，
            // 消息重试仍会被接受，不会被误判为过期事件丢弃。
            boolean accepted = eventOrdering.acceptAndRun(orderingSubscriptionId, eventUpdatedAt,
                    () -> subscriptionInvoiceService.createForSubscription(command)
                            .ifPresent(invoice -> log.info(
                                    "已生成订阅账单: subscriptionId={}, number={}",
                                    command.subscriptionId(), invoice.number())));
            if (!accepted) {
                log.info("丢弃过期的订阅账单事件: eventId={}, subscriptionId={}",
                        envelope.eventId(), orderingSubscriptionId);
            }
        } catch (DataIntegrityViolationException exception) {
            // 仅当订阅周期唯一索引 uk_invoices_subscription_period 对应的账单确实存在时，
            // 才说明这是重复事件；编号冲突、计数器并发插入等真实失败必须重新抛出。
            if (isDuplicateEvent(command, exception)) {
                eventOrdering.markProcessed(orderingSubscriptionId, eventUpdatedAt);
                log.info("订阅账单已存在，按幂等成功处理: eventId={}", envelope.eventId());
                return;
            }
            log.error("订阅账单写入冲突且未找到已有账单，按失败重试: eventId={}",
                    envelope.eventId(), exception);
            throw exception;
        } catch (RuntimeException exception) {
            log.error("订阅账单生成失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }

    /**
     * 用业务幂等键回查账单。无法确认重复时保守地按真实失败处理。
     */
    private boolean isDuplicateEvent(SubscriptionInvoiceCommand command,
                                     DataIntegrityViolationException exception) {
        try {
            return subscriptionInvoiceService.existsForSubscription(
                    command.subscriptionId(), command.periodStart());
        } catch (RuntimeException queryFailure) {
            exception.addSuppressed(queryFailure);
            return false;
        }
    }

    private static SubscriptionInvoiceCommand toCommand(EventEnvelope envelope) {
        UUID tenantId = parseUuid(envelope.data().get("tenantId"));
        UUID customerId = parseUuid(envelope.data().get("customerId"));
        UUID subscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        UUID planId = parseUuid(envelope.data().get("planId"));
        UUID priceId = parseUuid(envelope.data().get("priceId"));
        Instant periodStart = parseInstant(envelope.data().get("currentPeriodStart"));
        Instant periodEnd = parseInstant(envelope.data().get("currentPeriodEnd"));
        if (tenantId == null || customerId == null || subscriptionId == null
                || planId == null || priceId == null || periodStart == null || periodEnd == null) {
            return null;
        }
        boolean trial = "TRIALING".equals(String.valueOf(envelope.data().get("status")));
        // 新购归档价的拦截在结账完成侧；支付成功后价格才被归档的竞态必须照常出账
        return new SubscriptionInvoiceCommand(tenantId, customerId, subscriptionId, planId,
                priceId, periodStart, periodEnd, trial);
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