package com.barezen.saas.subscription.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.subscription.outbox.OutboxEventEntity;
import com.barezen.saas.subscription.outbox.OutboxEventRepository;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import com.barezen.saas.subscription.subscription.SubscriptionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 订阅事件生产者契约：写入 Outbox 的事件类型必须与 {@link EventTypes} 登记一致。
 */
class SubscriptionEventPublisherTest {

    private static final Instant PERIOD_START = Instant.parse("2026-11-01T00:00:00Z");
    private static final Instant PERIOD_END = Instant.parse("2026-12-01T00:00:00Z");

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);

    @Test
    void storesEverySubscriptionEventUnderRegisteredType() {
        SubscriptionEventPublisher publisher = new SubscriptionEventPublisher(repository, true);
        List<String> types = List.of(
                EventTypes.SUBSCRIPTION_CREATED,
                EventTypes.SUBSCRIPTION_RENEWED,
                EventTypes.SUBSCRIPTION_CANCELED,
                EventTypes.SUBSCRIPTION_CANCEL_SCHEDULED,
                EventTypes.SUBSCRIPTION_RESUMED,
                EventTypes.SUBSCRIPTION_PAST_DUE,
                EventTypes.SUBSCRIPTION_PAUSED,
                EventTypes.SUBSCRIPTION_EXPIRED);
        SubscriptionEntity subscription = subscription();

        for (String type : types) {
            publisher.publish(type, subscription, "detail");
        }

        ArgumentCaptor<OutboxEventEntity> captor =
                ArgumentCaptor.forClass(OutboxEventEntity.class);
        verify(repository, times(types.size())).save(captor.capture());
        List<String> stored = captor.getAllValues().stream()
                .map(OutboxEventEntity::getEventType)
                .toList();
        assertEquals(types, stored);
    }

    @Test
    void writesNothingWhenEventsDisabled() {
        SubscriptionEventPublisher publisher = new SubscriptionEventPublisher(repository, false);

        publisher.publish(EventTypes.SUBSCRIPTION_CREATED, subscription(), null);

        verify(repository, never()).save(any());
    }

    private static SubscriptionEntity subscription() {
        SubscriptionEntity subscription = new SubscriptionEntity();
        subscription.setId(UUID.randomUUID());
        subscription.setTenantId(UUID.randomUUID());
        subscription.setCustomerId(UUID.randomUUID());
        subscription.setPlanId(UUID.randomUUID());
        subscription.setPriceId(UUID.randomUUID());
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setCurrentPeriodStart(PERIOD_START);
        subscription.setCurrentPeriodEnd(PERIOD_END);
        return subscription;
    }
}
