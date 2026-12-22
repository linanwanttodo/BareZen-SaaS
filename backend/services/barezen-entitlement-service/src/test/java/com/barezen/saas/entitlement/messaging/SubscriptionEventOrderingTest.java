package com.barezen.saas.entitlement.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 订阅事件顺序判定的事务边界：业务失败时游标必须回滚。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.jpa.open-in-view=false",
                "spring.datasource.url=jdbc:h2:mem:entitlementordering;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "management.server.port=0",
                "barezen.security.trust-incoming-trace-parent=false",
                "barezen.entitlement.events-enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false"
        })
class SubscriptionEventOrderingTest {

    @Autowired
    private SubscriptionEventOrdering ordering;

    @Autowired
    private SubscriptionEventCursorRepository cursorRepository;

    @Test
    void rollsBackCursorWhenBusinessFails() {
        UUID subscriptionId = UUID.randomUUID();
        Instant updatedAt = Instant.parse("2026-12-01T00:00:00Z");

        assertThrows(IllegalStateException.class, () -> ordering.acceptAndRun(
                subscriptionId, updatedAt, () -> {
                    throw new IllegalStateException("业务处理失败");
                }));
        assertTrue(cursorRepository.findById(subscriptionId).isEmpty());

        AtomicInteger executed = new AtomicInteger();
        assertTrue(ordering.acceptAndRun(subscriptionId, updatedAt, executed::incrementAndGet));
        assertEquals(1, executed.get());
        assertEquals(updatedAt,
                cursorRepository.findById(subscriptionId).orElseThrow().getUpdatedAt());
    }

    @Test
    void rejectsStaleAndDuplicateEventsAndAcceptsNewer() {
        UUID subscriptionId = UUID.randomUUID();
        Instant first = Instant.parse("2026-12-01T00:00:00Z");
        AtomicInteger executed = new AtomicInteger();

        assertTrue(ordering.acceptAndRun(subscriptionId, first, executed::incrementAndGet));
        assertFalse(ordering.acceptAndRun(subscriptionId, first, executed::incrementAndGet));
        assertFalse(ordering.acceptAndRun(
                subscriptionId, first.minusSeconds(1), executed::incrementAndGet));
        assertEquals(1, executed.get());

        Instant second = first.plusSeconds(1);
        assertTrue(ordering.acceptAndRun(subscriptionId, second, executed::incrementAndGet));
        assertEquals(2, executed.get());
        assertEquals(second,
                cursorRepository.findById(subscriptionId).orElseThrow().getUpdatedAt());
    }

    @Test
    void acceptsLegacyEventWithoutTimestampWithoutCursor() {
        UUID subscriptionId = UUID.randomUUID();
        AtomicInteger executed = new AtomicInteger();

        assertTrue(ordering.acceptAndRun(subscriptionId, null, executed::incrementAndGet));
        assertEquals(1, executed.get());
        assertTrue(cursorRepository.findById(subscriptionId).isEmpty());
    }
}
