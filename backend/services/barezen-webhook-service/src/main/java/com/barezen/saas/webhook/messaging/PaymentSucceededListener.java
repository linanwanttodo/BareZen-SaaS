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
 * 支付成功事件消费者。
 *
 * <p>按租户找到订阅了该事件的活跃端点，登记投递并立即尝试一次；
 * 失败由投递记录的重试调度继续处理。事件解析失败直接进入死信队列。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.webhook.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class PaymentSucceededListener {

    public static final String EVENT_TYPE = "payment.intent.succeeded";

    private static final Logger log = LoggerFactory.getLogger(PaymentSucceededListener.class);

    private final WebhookService webhookService;

    public PaymentSucceededListener(WebhookService webhookService) {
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
        if (!EVENT_TYPE.equals(envelope.eventType())) {
            log.warn("收到非支付成功事件，忽略: eventType={}", envelope.eventType());
            return;
        }
        try {
            int delivered = webhookService.deliverEvent(envelope);
            if (delivered > 0) {
                log.info("支付成功事件已登记投递 {} 个端点: eventId={}", delivered,
                        envelope.eventId());
            }
        } catch (RuntimeException exception) {
            log.error("支付成功事件投递登记失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}