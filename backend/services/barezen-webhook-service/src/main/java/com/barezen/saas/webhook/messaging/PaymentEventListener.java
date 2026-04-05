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
 * 支付事件消费者。
 *
 * <p>消费支付成功与退款成功事件，按租户端点投递；事件解析失败直接进入死信队列。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.webhook.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class PaymentEventListener {

    public static final String EVENT_PREFIX = "payment.";

    private static final Logger log = LoggerFactory.getLogger(PaymentEventListener.class);

    private final WebhookService webhookService;

    public PaymentEventListener(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @RabbitListener(queues = "#{@paymentSucceededQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("支付成功事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        if (!envelope.eventType().startsWith(EVENT_PREFIX)) {
            log.warn("收到非支付事件，忽略: eventType={}", envelope.eventType());
            return;
        }
        try {
            int delivered = webhookService.deliverEvent(envelope);
            if (delivered > 0) {
                log.info("支付事件已登记投递 {} 个端点: eventId={}", delivered,
                        envelope.eventId());
            }
        } catch (RuntimeException exception) {
            log.error("支付事件投递登记失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}