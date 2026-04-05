package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.notification.service.RefundReceiptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 退款成功通知消费者。
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class RefundSucceededNotificationListener {

    public static final String EVENT_TYPE = "payment.refund.succeeded";

    private static final Logger log = LoggerFactory.getLogger(
            RefundSucceededNotificationListener.class);

    private final RefundReceiptService refundReceiptService;

    public RefundSucceededNotificationListener(RefundReceiptService refundReceiptService) {
        this.refundReceiptService = refundReceiptService;
    }

    @RabbitListener(queues = "#{@refundSucceededQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("退款事件无法解析，转入死信队列");
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        try {
            refundReceiptService.handle(envelope);
        } catch (RuntimeException exception) {
            log.error("退款通知处理失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}
