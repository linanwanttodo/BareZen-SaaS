package com.barezen.saas.billing.messaging;

import com.barezen.saas.billing.service.RefundInvoiceService;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 全额退款事件消费者，冲正对应账单。
 */
@Component
@ConditionalOnProperty(name = "barezen.billing.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class RefundSucceededBillingListener {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_REFUND_SUCCEEDED;

    private static final Logger log = LoggerFactory.getLogger(
            RefundSucceededBillingListener.class);

    private final RefundInvoiceService refundInvoiceService;

    public RefundSucceededBillingListener(RefundInvoiceService refundInvoiceService) {
        this.refundInvoiceService = refundInvoiceService;
    }

    @RabbitListener(queues = "#{@refundBillingQueue.name}")
    public void onMessage(Message message) {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            throw new AmqpRejectAndDontRequeueException("事件格式不合法", exception);
        }
        Object fullRefund = envelope.data().get("fullRefund");
        if (!Boolean.TRUE.equals(fullRefund)) {
            return;
        }
        UUID customerId = parseUuid(envelope.data().get("customerId"));
        UUID subscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        Object paidAmount = envelope.data().get("paidAmount");
        if (customerId == null || !(paidAmount instanceof Number number)) {
            log.warn("退款事件字段不完整，跳过账单冲正: eventId={}", envelope.eventId());
            return;
        }
        try {
            refundInvoiceService.markRefunded(parseUuid(envelope.data().get("refundId")),
                    customerId, subscriptionId, number.longValue(), true);
        } catch (RuntimeException exception) {
            log.error("退款账单冲正失败: eventId={}", envelope.eventId(), exception);
            throw exception;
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
}
