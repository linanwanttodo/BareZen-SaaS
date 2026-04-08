package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.notification.service.RefundFailureNotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 退款失败通知消费者。
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class RefundFailedNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(
            RefundFailedNotificationListener.class);

    private final RefundFailureNotificationService service;

    public RefundFailedNotificationListener(RefundFailureNotificationService service) {
        this.service = service;
    }

    @RabbitListener(queues = "#{@refundFailedQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        try {
            service.handle(envelope);
        } catch (RuntimeException exception) {
            log.error("退款失败通知处理失败: eventId={}", envelope.eventId(), exception);
            throw exception;
        }
    }
}
