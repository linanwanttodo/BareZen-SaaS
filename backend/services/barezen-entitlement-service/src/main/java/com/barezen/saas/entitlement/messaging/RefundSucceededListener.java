package com.barezen.saas.entitlement.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.entitlement.service.RefundRevocationService;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 全额退款事件消费者，撤销客户当前有效权益。
 */
@Component
@ConditionalOnProperty(name = "barezen.entitlement.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class RefundSucceededListener {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_REFUND_SUCCEEDED;

    private static final Logger log = LoggerFactory.getLogger(RefundSucceededListener.class);

    private final RefundRevocationService refundRevocationService;

    public RefundSucceededListener(RefundRevocationService refundRevocationService) {
        this.refundRevocationService = refundRevocationService;
    }

    @RabbitListener(queues = "#{@refundSucceededEntitlementQueue.name}")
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
        UUID subscriptionId = parseUuid(envelope.data().get("subscriptionId"));
        if (subscriptionId == null) {
            // 缺少订阅归属时不按客户全量撤销：一个订阅的退款不能牵连其他订阅与手工授权
            log.warn("退款事件缺少订阅归属，跳过权益撤销: eventId={}", envelope.eventId());
            return;
        }
        try {
            refundRevocationService.revokeActiveEntitlementsBySubscription(subscriptionId);
        } catch (RuntimeException exception) {
            log.error("退款权益撤销失败: eventId={}", envelope.eventId(), exception);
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
