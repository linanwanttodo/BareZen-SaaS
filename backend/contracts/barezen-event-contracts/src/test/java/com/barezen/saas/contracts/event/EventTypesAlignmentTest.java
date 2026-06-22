package com.barezen.saas.contracts.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 事件类型契约对齐测试。
 *
 * <p>保证 {@link EventTypes} 与实际生产者发出、消费者匹配的事件类型一致：
 * 生产者清单每条都必须登记；每个常量都必须有生产者或显式登记为保留。
 * 新增或下线事件时，先改生产者/消费者，再同步本清单与 {@link EventTypes}。</p>
 */
class EventTypesAlignmentTest {

    /**
     * 真实生产者发出的事件类型清单，须与生产者代码逐条对应。
     */
    private static final Set<String> PRODUCER_EVENT_TYPES = Set.of(
            // PaymentEventPublisher.publishIntentSucceeded
            "payment.intent.succeeded",
            // PaymentEventPublisher.publishRefundSucceeded
            "payment.refund.succeeded",
            // PaymentEventPublisher.publishRefundFailed
            "payment.refund.failed",
            // SubscriptionEventPublisher.publish(EVENT_CREATED)
            "subscription.subscription.created",
            // SubscriptionEventPublisher.publish(EVENT_RENEWED)
            "subscription.subscription.renewed",
            // SubscriptionEventPublisher.publish(EVENT_CANCELED)
            "subscription.subscription.canceled",
            // SubscriptionEventPublisher.publish(EVENT_CANCEL_SCHEDULED)
            "subscription.subscription.cancel_scheduled",
            // SubscriptionEventPublisher.publish(EVENT_RESUMED)
            "subscription.subscription.resumed",
            // SubscriptionEventPublisher.publish(EVENT_PAST_DUE)
            "subscription.subscription.past_due",
            // SubscriptionEventPublisher.publish(EVENT_PAUSED)
            "subscription.subscription.paused",
            // SubscriptionEventPublisher.publish(EVENT_EXPIRED)
            "subscription.subscription.expired");

    /**
     * 已登记但暂无生产者的保留类型。当前为空；确需预埋时必须在此显式登记。
     */
    private static final Set<String> RESERVED_EVENT_TYPES = Set.of();

    @Test
    void everyProducerEventTypeIsRegistered() {
        Set<String> registered = new HashSet<>(EventTypes.all());
        for (String type : PRODUCER_EVENT_TYPES) {
            assertTrue(registered.contains(type), "生产者事件类型未在 EventTypes 登记: " + type);
        }
    }

    @Test
    void everyRegisteredTypeHasProducerOrIsReserved() {
        Set<String> accounted = new HashSet<>(PRODUCER_EVENT_TYPES);
        accounted.addAll(RESERVED_EVENT_TYPES);

        assertEquals(accounted, new HashSet<>(EventTypes.all()),
                "EventTypes 中存在既无生产者也未标记保留的类型");
    }

    @Test
    void declaredConstantsMatchAll() throws ReflectiveOperationException {
        Set<String> declared = new HashSet<>();
        for (Field field : EventTypes.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers)
                    && field.getType() == String.class) {
                declared.add((String) field.get(null));
            }
        }

        assertEquals(declared, new HashSet<>(EventTypes.all()),
                "EventTypes 常量与 all() 清单不一致，新增常量必须同步登记");
    }

    @Test
    void allContainsNoDuplicates() {
        assertEquals(EventTypes.all().size(), new HashSet<>(EventTypes.all()).size(),
                "EventTypes.all() 存在重复类型");
    }

    @Test
    void everyRegisteredTypePassesEnvelopeValidation() {
        for (String type : EventTypes.all()) {
            EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(), type, 1, Instant.now(),
                    "test-producer", null, null, null, null, null, Map.of());
            assertEquals(type, envelope.eventType());
        }
    }
}
