package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.notification.service.PaymentReceiptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 支付成功通知消费者。
 *
 * <p>解析事件后交给回执业务；格式错误进入死信队列，
 * 业务跳过（模板缺失、客户不存在）正常确认。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class PaymentSucceededNotificationListener {

    public static final String EVENT_TYPE = "payment.intent.succeeded";

    private static final Logger log = LoggerFactory.getLogger(
            PaymentSucceededNotificationListener.class);

    private final PaymentReceiptService paymentReceiptService;

    public PaymentSucceededNotificationListener(PaymentReceiptService paymentReceiptService) {
        this.paymentReceiptService = paymentReceiptService;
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
        try {
            paymentReceiptService.handle(envelope);
        } catch (RuntimeException exception) {
            log.error("支付回执处理失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}