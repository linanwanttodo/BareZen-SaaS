package com.barezen.saas.payment.messaging;

import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 支付事件发布。
 *
 * <p>事件在事务提交后发送，发布失败只记录日志，不回滚支付结果。
 * 后续由 Outbox 补偿未送达的事件。</p>
 */
@Component
public class PaymentEventPublisher {

    public static final String EVENT_TYPE_PAYMENT_INTENT_SUCCEEDED = "payment.intent.succeeded";

    private static final Logger log = LoggerFactory.getLogger(PaymentEventPublisher.class);
    private static final String PRODUCER = "barezen-payment-service";
    private static final String AGGREGATE_TYPE = "payment_intent";

    private final RabbitTemplate rabbitTemplate;
    private final boolean eventsEnabled;

    public PaymentEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${barezen.payment.events-enabled:true}") boolean eventsEnabled) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsEnabled = eventsEnabled;
    }

    /**
     * 发布支付成功事件。关闭事件开关时直接返回，便于本地与测试脱离 RabbitMQ。
     */
    public void publishIntentSucceeded(PaymentIntentEntity intent) {
        if (!eventsEnabled) {
            return;
        }
        EventEnvelope envelope = buildEnvelope(intent);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send(envelope);
                        }
                    });
        } else {
            send(envelope);
        }
    }

    private static EventEnvelope buildEnvelope(PaymentIntentEntity intent) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paymentIntentId", intent.getId().toString());
        data.put("tenantId", intent.getTenantId().toString());
        data.put("customerId", intent.getCustomerId().toString());
        data.put("subscriptionId", intent.getSubscriptionId() == null
                ? null : intent.getSubscriptionId().toString());
        data.put("amount", intent.getAmount());
        data.put("currency", intent.getCurrency());

        return new EventEnvelope(
                UUID.randomUUID(),
                EVENT_TYPE_PAYMENT_INTENT_SUCCEEDED,
                1,
                Instant.now(),
                PRODUCER,
                intent.getTenantId().toString(),
                AGGREGATE_TYPE,
                intent.getId().toString(),
                null,
                null,
                data);
    }

    private void send(EventEnvelope envelope) {
        try {
            rabbitTemplate.convertAndSend(TopologyNames.EVENTS_EXCHANGE, envelope.eventType(),
                    EventMessages.toMessage(envelope));
        } catch (RuntimeException exception) {
            log.error("支付成功事件发布失败，待 Outbox 补偿: eventId={}", envelope.eventId(),
                    exception);
        }
    }
}