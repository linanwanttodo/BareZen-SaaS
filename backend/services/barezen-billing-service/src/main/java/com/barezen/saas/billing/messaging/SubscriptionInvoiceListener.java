package com.barezen.saas.billing.messaging;

import com.barezen.saas.billing.service.SubscriptionInvoiceCommand;
import com.barezen.saas.billing.service.SubscriptionInvoiceService;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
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

    public static final String EVENT_CREATED = "subscription.subscription.created";
    public static final String EVENT_RENEWED = "subscription.subscription.renewed";

    private static final Logger log = LoggerFactory.getLogger(SubscriptionInvoiceListener.class);

    private final SubscriptionInvoiceService subscriptionInvoiceService;

    public SubscriptionInvoiceListener(SubscriptionInvoiceService subscriptionInvoiceService) {
        this.subscriptionInvoiceService = subscriptionInvoiceService;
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
        try {
            SubscriptionInvoiceCommand command = toCommand(envelope);
            if (command == null) {
                log.warn("订阅事件字段不完整，跳过账单: eventId={}", envelope.eventId());
                return;
            }
            subscriptionInvoiceService.createForSubscription(command)
                    .ifPresent(invoice -> log.info("已生成订阅账单: subscriptionId={}, number={}",
                            command.subscriptionId(), invoice.number()));
        } catch (DataIntegrityViolationException exception) {
            // 并发重复事件由唯一索引兜底，说明账单已由另一条消息生成
            log.info("订阅账单已存在，按幂等成功处理: eventId={}", envelope.eventId());
        } catch (RuntimeException exception) {
            log.error("订阅账单生成失败: eventId={}", envelope.eventId(), exception);
            throw exception;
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
        boolean archivedPriceAllowed = EVENT_CREATED.equals(envelope.eventType())
                || EVENT_RENEWED.equals(envelope.eventType());
        return new SubscriptionInvoiceCommand(tenantId, customerId, subscriptionId, planId,
                priceId, periodStart, periodEnd, trial, archivedPriceAllowed);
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