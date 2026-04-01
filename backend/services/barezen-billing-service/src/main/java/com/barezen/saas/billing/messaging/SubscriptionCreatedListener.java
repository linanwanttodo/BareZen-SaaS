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
 * 订阅创建事件消费者。
 *
 * <p>从事件读取订阅周期与套餐价格标识，生成并定稿首期账单。
 * 事件格式错误进入死信队列；目录不可用时跳过并记录日志。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.billing.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class SubscriptionCreatedListener {

    public static final String EVENT_TYPE = "subscription.subscription.created";

    private static final Logger log = LoggerFactory.getLogger(SubscriptionCreatedListener.class);

    private final SubscriptionInvoiceService subscriptionInvoiceService;

    public SubscriptionCreatedListener(SubscriptionInvoiceService subscriptionInvoiceService) {
        this.subscriptionInvoiceService = subscriptionInvoiceService;
    }

    @RabbitListener(queues = "#{@subscriptionCreatedQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("订阅创建事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        if (!EVENT_TYPE.equals(envelope.eventType())) {
            log.warn("收到非订阅创建事件，忽略: eventType={}", envelope.eventType());
            return;
        }
        try {
            SubscriptionInvoiceCommand command = toCommand(envelope);
            if (command == null) {
                log.warn("订阅创建事件字段不完整，跳过账单: eventId={}", envelope.eventId());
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
        return new SubscriptionInvoiceCommand(tenantId, customerId, subscriptionId, planId,
                priceId, periodStart, periodEnd);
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