package com.barezen.saas.payment.outbox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Pageable;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Outbox 多实例认领：只有认领成功的实例投递，失败释放认领并退避。
 */
class PaymentOutboxDispatcherTest {

    private static final String PAYLOAD = new String(EnvelopeCodec.encode(new EventEnvelope(
            UUID.randomUUID(),
            "payment.intent.succeeded",
            1,
            Instant.parse("2026-12-02T08:00:00Z"),
            "barezen-payment-service",
            "tenant-1",
            "payment_intent",
            "intent-1",
            "4bf92f3577b34da6a3ce929d0e0e4736",
            "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
            Map.of("amount", 1000))), StandardCharsets.UTF_8);

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final PaymentOutboxDispatcher dispatcher =
            new PaymentOutboxDispatcher(repository, rabbitTemplate, meterRegistry);

    private OutboxEventEntity event;

    @BeforeEach
    void setUp() {
        event = new OutboxEventEntity();
        event.setId(UUID.randomUUID());
        event.setEventId(UUID.randomUUID());
        event.setEventType("payment.intent.succeeded");
        event.setPayload(PAYLOAD);
        event.setAttempts(0);
        event.setNextAttemptAt(Instant.now().minusSeconds(5));
        event.setCreatedAt(Instant.now().minusSeconds(10));
        when(repository.findDue(any(), any(), any(Pageable.class))).thenReturn(List.of(event));
    }

    @Test
    void skipsEventClaimedByAnotherInstance() {
        when(repository.claim(eq(event.getId()), any(), any())).thenReturn(0);

        dispatcher.dispatchDueEvents();

        verify(rabbitTemplate, never())
                .convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
        verify(repository, never()).markPublished(any(), any());
        verify(repository, never()).reschedule(any(), anyInt(), any());
    }

    @Test
    void marksPublishedAfterBrokerAck() {
        when(repository.claim(eq(event.getId()), any(), any())).thenReturn(1);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                any(CorrelationData.class));

        dispatcher.dispatchDueEvents();

        verify(repository).markPublished(eq(event.getId()), any());
        verify(repository, never()).reschedule(any(), anyInt(), any());
    }

    @Test
    void exhaustedRetriesUseCappedBackoffInsteadOfYearLongFreeze() {
        event.setAttempts(9);
        when(repository.claim(eq(event.getId()), any(), any())).thenReturn(1);
        doThrow(new IllegalStateException("broker 未确认事件"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(CorrelationData.class));
        Instant before = Instant.now();

        dispatcher.dispatchDueEvents();

        ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).reschedule(eq(event.getId()), eq(10), nextAttemptAt.capture());
        Instant scheduled = nextAttemptAt.getValue();
        long window = PaymentOutboxDispatcher.MAX_BACKOFF_SECONDS;
        assertTrue(!scheduled.isBefore(before.plusSeconds(window - 5)));
        assertTrue(scheduled.isBefore(before.plusSeconds(window + 5)));
    }

    @Test
    void releasesClaimAndBacksOffWhenPublishFails() {
        when(repository.claim(eq(event.getId()), any(), any())).thenReturn(1);
        doThrow(new IllegalStateException("broker 未确认事件"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(CorrelationData.class));
        Instant before = Instant.now();

        dispatcher.dispatchDueEvents();

        ArgumentCaptor<Instant> nextAttemptAt = ArgumentCaptor.forClass(Instant.class);
        verify(repository).reschedule(eq(event.getId()), eq(1), nextAttemptAt.capture());
        assertTrue(!nextAttemptAt.getValue().isBefore(before));
        verify(repository, never()).markPublished(any(), any());
    }

    @Test
    void reportsPendingBacklogGauges() {
        when(repository.countByPublishedAtIsNull()).thenReturn(7L);
        when(repository.findOldestPendingCreatedAt())
                .thenReturn(Instant.now().minusSeconds(120));

        assertEquals(7.0, meterRegistry.get("barezen.outbox.pending")
                .tag("service", "payment").gauge().value(), 0.001);
        double age = meterRegistry.get("barezen.outbox.oldest_pending_age_seconds")
                .tag("service", "payment").gauge().value();
        assertTrue(age >= 119 && age <= 125, "最老未发布事件年龄不正确: " + age);

        when(repository.findOldestPendingCreatedAt()).thenReturn(null);
        assertEquals(0.0, meterRegistry.get("barezen.outbox.oldest_pending_age_seconds")
                .tag("service", "payment").gauge().value(), 0.001);
    }
}
