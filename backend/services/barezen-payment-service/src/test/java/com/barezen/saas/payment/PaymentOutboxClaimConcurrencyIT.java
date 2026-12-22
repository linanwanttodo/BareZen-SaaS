package com.barezen.saas.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.payment.outbox.OutboxEventEntity;
import com.barezen.saas.payment.outbox.OutboxEventRepository;
import com.barezen.saas.payment.outbox.PaymentOutboxDispatcher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 支付 Outbox 认领与投递在真实 PostgreSQL 上的并发约束。
 *
 * <p>两个调度实例同时扫描同一批到期事件时，依赖条件更新原子认领保证每条事件
 * 只被一个实例发布；发布确认后标记已发布并释放认领。使用记录型 RabbitTemplate
 * 模拟 broker 确认，不依赖真实消息队列。无 Docker 自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=true",
                "spring.flyway.locations=classpath:db/migration",
                "spring.jpa.hibernate.ddl-auto=none",
                "spring.jpa.open-in-view=false",
                "spring.datasource.driver-class-name=org.postgresql.Driver",
                "spring.datasource.hikari.maximum-pool-size=10",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "management.health.rabbit.enabled=false",
                "management.endpoint.health.group.readiness.include=readinessState,db",
                "barezen.payment.events-enabled=false",
                "barezen.payment.outbox-initial-delay-ms=3600000",
                "barezen.payment.refund-retry-initial-delay-ms=3600000",
                "barezen.payment.intent-expiry-initial-delay-ms=3600000",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.payments.stripe.webhook-secret=whsec_test_local"
        })
class PaymentOutboxClaimConcurrencyIT {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
                    .withDatabaseName("barezen_payment_outbox")
                    .withUsername("barezen")
                    .withPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    /**
     * 记录投递次数并立即返回 publisher confirm ack 的 RabbitTemplate。
     */
    private static final class RecordingRabbitTemplate extends RabbitTemplate {
        private final Map<String, AtomicInteger> deliveries = new ConcurrentHashMap<>();
        private final Map<String, String> routingKeys = new ConcurrentHashMap<>();
        private final long delayMillis;

        RecordingRabbitTemplate(long delayMillis) {
            this.delayMillis = delayMillis;
        }

        @Override
        public void convertAndSend(String exchange, String routingKey, Object message,
                                   CorrelationData correlationData) {
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("投递被中断", exception);
                }
            }
            deliveries.computeIfAbsent(correlationData.getId(), key -> new AtomicInteger())
                    .incrementAndGet();
            routingKeys.put(correlationData.getId(), routingKey);
            correlationData.getFuture().complete(new CorrelationData.Confirm(true, null));
        }
    }

    @Test
    void concurrentDispatchersPublishEachEventExactlyOnce() throws Exception {
        Instant now = Instant.now();
        List<OutboxEventEntity> events = seedDueEvents(20, now);
        RecordingRabbitTemplate rabbitTemplate = new RecordingRabbitTemplate(5);
        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        PaymentOutboxDispatcher first = new PaymentOutboxDispatcher(
                outboxEventRepository, rabbitTemplate, meterRegistry);
        PaymentOutboxDispatcher second = new PaymentOutboxDispatcher(
                outboxEventRepository, rabbitTemplate, meterRegistry);
        assertEquals(20.0, meterRegistry.get("barezen.outbox.pending")
                .tag("service", "payment").gauge().value(), 0.001,
                "积压指标应反映未发布事件数");
        assertTrue(meterRegistry.get("barezen.outbox.oldest_pending_age_seconds")
                .tag("service", "payment").gauge().value() >= 60,
                "最老未发布事件年龄应基于数据库创建时间计算");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<?> one = executor.submit(() -> {
                await(start);
                first.dispatchDueEvents();
            });
            Future<?> two = executor.submit(() -> {
                await(start);
                second.dispatchDueEvents();
            });
            start.countDown();
            one.get(30, TimeUnit.SECONDS);
            two.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(events.size(), rabbitTemplate.deliveries.size(),
                "每个事件都应被投递一次");
        for (OutboxEventEntity event : events) {
            String eventId = event.getEventId().toString();
            assertEquals(1, rabbitTemplate.deliveries.get(eventId).get(),
                    "同一事件不能被重复投递: " + eventId);
            assertEquals(EventTypes.PAYMENT_INTENT_SUCCEEDED,
                    rabbitTemplate.routingKeys.get(eventId),
                    "投递路由键应为事件类型");
            OutboxEventEntity stored = outboxEventRepository.findById(event.getId())
                    .orElseThrow();
            assertNotNull(stored.getPublishedAt(), "事件应标记已发布: " + eventId);
            assertNull(stored.getClaimedAt(), "发布后应释放认领: " + eventId);
            assertEquals(0, stored.getAttempts(), "成功投递不应增加重试次数: " + eventId);
        }
        assertEquals(0.0, meterRegistry.get("barezen.outbox.pending")
                .tag("service", "payment").gauge().value(), 0.001,
                "全部发布后积压指标应归零");
        assertEquals(0.0, meterRegistry.get("barezen.outbox.oldest_pending_age_seconds")
                .tag("service", "payment").gauge().value(), 0.001,
                "无积压时最老未发布事件年龄应为 0");
    }

    @Test
    void staleClaimIsTakenOverAndPublishedOnce() {
        Instant now = Instant.now();
        OutboxEventEntity event = newEvent(now.minusSeconds(120), now.minusSeconds(60));
        event.setClaimedAt(now.minus(Duration.ofMinutes(3)));
        outboxEventRepository.saveAndFlush(event);

        RecordingRabbitTemplate rabbitTemplate = new RecordingRabbitTemplate(0);
        PaymentOutboxDispatcher dispatcher = new PaymentOutboxDispatcher(
                outboxEventRepository, rabbitTemplate, new SimpleMeterRegistry());
        dispatcher.dispatchDueEvents();

        assertEquals(1, rabbitTemplate.deliveries.get(event.getEventId().toString()).get(),
                "认领超时的事件应被接管并投递一次");
        OutboxEventEntity stored = outboxEventRepository.findById(event.getId()).orElseThrow();
        assertNotNull(stored.getPublishedAt(), "接管后应标记已发布");
        assertNull(stored.getClaimedAt(), "接管发布后应释放认领");
    }

    private List<OutboxEventEntity> seedDueEvents(int count, Instant now) {
        List<OutboxEventEntity> events = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            events.add(newEvent(now.minusSeconds(120).plusMillis(index), now.minusSeconds(60)));
        }
        return outboxEventRepository.saveAllAndFlush(events);
    }

    private static OutboxEventEntity newEvent(Instant createdAt, Instant nextAttemptAt) {
        UUID eventId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("paymentIntentId", UUID.randomUUID().toString());
        data.put("tenantId", tenantId.toString());
        data.put("customerId", UUID.randomUUID().toString());
        data.put("amount", 1000L);
        data.put("currency", "CNY");
        EventEnvelope envelope = new EventEnvelope(eventId, EventTypes.PAYMENT_INTENT_SUCCEEDED,
                1, createdAt, "barezen-payment-service", tenantId.toString(), "payment_intent",
                UUID.randomUUID().toString(), null, null, data);

        OutboxEventEntity event = new OutboxEventEntity();
        event.setId(UUID.randomUUID());
        event.setEventId(eventId);
        event.setEventType(envelope.eventType());
        event.setPayload(new String(EnvelopeCodec.encode(envelope), StandardCharsets.UTF_8));
        event.setAttempts(0);
        event.setNextAttemptAt(nextAttemptAt);
        event.setCreatedAt(createdAt);
        return event;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS), "并发线程未就绪");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待并发开始被中断", exception);
        }
    }
}
