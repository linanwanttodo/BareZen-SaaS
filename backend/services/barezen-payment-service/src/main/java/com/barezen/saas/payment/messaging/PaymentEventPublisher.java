package com.barezen.saas.payment.messaging;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.outbox.OutboxEventEntity;
import com.barezen.saas.payment.outbox.OutboxEventRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 支付事件发布。
 *
 * <p>事件与支付状态在同一事务内写入 Outbox，由调度器可靠投递；
 * 发布失败不会回滚支付结果，也不会丢失事件。</p>
 */
@Component
public class PaymentEventPublisher {

    public static final String EVENT_TYPE_PAYMENT_INTENT_SUCCEEDED = "payment.intent.succeeded";
    public static final String EVENT_TYPE_REFUND_SUCCEEDED = "payment.refund.succeeded";
    public static final String EVENT_TYPE_REFUND_FAILED = "payment.refund.failed";

    private static final String PRODUCER = "barezen-payment-service";
    private static final String AGGREGATE_TYPE = "payment_intent";

    private final OutboxEventRepository outboxEventRepository;
    private final boolean eventsEnabled;

    public PaymentEventPublisher(OutboxEventRepository outboxEventRepository,
                                 @Value("${barezen.payment.events-enabled:true}")
                                 boolean eventsEnabled) {
        this.outboxEventRepository = outboxEventRepository;
        this.eventsEnabled = eventsEnabled;
    }

    /**
     * 发布支付成功事件。关闭事件开关时直接返回，便于本地与测试脱离 RabbitMQ。
     */
    public void publishIntentSucceeded(PaymentIntentEntity intent) {
        if (!eventsEnabled) {
            return;
        }
        save(buildEnvelope(intent));
    }

    /**
     * 发布退款成功事件。
     */
    public void publishRefundSucceeded(PaymentIntentEntity intent, RefundEntity refund,
                                       long refundedTotal) {
        if (!eventsEnabled) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paymentIntentId", intent.getId().toString());
        data.put("refundId", refund.getId().toString());
        data.put("tenantId", intent.getTenantId().toString());
        data.put("customerId", intent.getCustomerId().toString());
        data.put("amount", refund.getAmount());
        data.put("refundedTotal", refundedTotal);
        data.put("paidAmount", intent.getAmount());
        data.put("fullRefund", refundedTotal >= intent.getAmount());
        data.put("currency", intent.getCurrency());
        data.put("subscriptionId", intent.getSubscriptionId() == null
                ? null : intent.getSubscriptionId().toString());
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(),
                EVENT_TYPE_REFUND_SUCCEEDED, 1, Instant.now(), PRODUCER,
                intent.getTenantId().toString(), "payment_refund", refund.getId().toString(),
                null, null, data);
        save(envelope);
    }

    /**
     * 发布退款失败事件，仅包含安全错误文案。
     */
    public void publishRefundFailed(PaymentIntentEntity intent, RefundEntity refund,
                                    String error) {
        if (!eventsEnabled) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paymentIntentId", intent.getId().toString());
        data.put("refundId", refund.getId().toString());
        data.put("tenantId", intent.getTenantId().toString());
        data.put("customerId", intent.getCustomerId().toString());
        data.put("amount", refund.getAmount());
        data.put("currency", intent.getCurrency());
        data.put("error", error);
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(),
                EVENT_TYPE_REFUND_FAILED, 1, Instant.now(), PRODUCER,
                intent.getTenantId().toString(), "payment_refund", refund.getId().toString(),
                null, null, data);
        save(envelope);
    }

    private void save(EventEnvelope envelope) {
        OutboxEventEntity event = new OutboxEventEntity();
        event.setId(UUID.randomUUID());
        event.setEventId(envelope.eventId());
        event.setEventType(envelope.eventType());
        event.setPayload(new String(EnvelopeCodec.encode(envelope), StandardCharsets.UTF_8));
        event.setAttempts(0);
        event.setNextAttemptAt(Instant.now());
        event.setCreatedAt(Instant.now());
        outboxEventRepository.save(event);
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
}
