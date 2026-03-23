package com.barezen.saas.webhook.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.webhook.service.WebhookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 订阅生命周期事件消费者。
 *
 * <p>处理创建、取消、恢复、计划取消与逾期事件，按端点订阅过滤后投递。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.webhook.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class SubscriptionEventListener {

    public static final String EVENT_PREFIX = "subscription.subscription.";

    private static final Logger log = LoggerFactory.getLogger(SubscriptionEventListener.class);

    private final WebhookService webhookService;

    public SubscriptionEventListener(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @RabbitListener(queues = "#{@subscriptionEventsQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("订阅事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        if (!envelope.eventType().startsWith(EVENT_PREFIX)) {
            log.warn("收到非订阅事件，忽略: eventType={}", envelope.eventType());
            return;
        }
        try {
            webhookService.deliverEvent(envelope);
        } catch (RuntimeException exception) {
            log.error("订阅事件投递登记失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}