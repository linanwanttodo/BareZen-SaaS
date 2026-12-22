package com.barezen.saas.subscription;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.subscription.checkout.CheckoutSessionEntity;
import com.barezen.saas.subscription.checkout.CheckoutSessionRepository;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.service.SubscriptionService;
import com.barezen.saas.subscription.web.CheckoutSessionView;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 结账对账游标查询与超窗会话关闭。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.profiles.active=dev",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.config.import=",
                "spring.flyway.enabled=false",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "spring.datasource.url=jdbc:h2:mem:checkoutcursor;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "barezen.subscription.events-enabled=false"
        })
class CheckoutSessionCursorTest {

    @Autowired
    private CheckoutSessionRepository checkoutSessionRepository;

    @Autowired
    private SubscriptionService subscriptionService;

    @Test
    void cursorTraversesAllExpiredSessionsIncludingEqualExpiresAt() {
        Instant now = Instant.now();
        Instant windowStart = now.minus(Duration.ofDays(7));
        Instant sharedExpiresAt = now.minus(Duration.ofHours(3));
        CheckoutSessionEntity first = saveSession(now.minus(Duration.ofHours(5)),
                CheckoutSessionStatus.OPEN);
        CheckoutSessionEntity second = saveSession(sharedExpiresAt, CheckoutSessionStatus.OPEN);
        CheckoutSessionEntity third = saveSession(sharedExpiresAt, CheckoutSessionStatus.OPEN);
        CheckoutSessionEntity fourth = saveSession(now.minus(Duration.ofHours(1)),
                CheckoutSessionStatus.OPEN);
        Set<UUID> expected = Set.of(first.getId(), second.getId(), third.getId(), fourth.getId());

        Set<UUID> seen = new LinkedHashSet<>();
        Instant cursorExpiresAt = Instant.EPOCH;
        UUID cursorId = new UUID(0L, 0L);
        while (true) {
            java.util.List<CheckoutSessionView> page = subscriptionService
                    .findExpiredOpenCheckoutSessions(windowStart, cursorExpiresAt, cursorId, 1);
            if (page.isEmpty()) {
                break;
            }
            CheckoutSessionView session = page.get(0);
            assertTrue(seen.add(session.id()), "分页出现重复会话: " + session.id());
            cursorExpiresAt = session.expiresAt();
            cursorId = session.id();
        }

        assertEquals(expected, seen);
    }

    @Test
    void expiresOnlyOldOpenSessionsBeyondWindow() {
        Instant now = Instant.now();
        Instant windowStart = now.minus(Duration.ofDays(7));
        CheckoutSessionEntity oldOpen = saveSession(windowStart.minusSeconds(3600),
                CheckoutSessionStatus.OPEN);
        CheckoutSessionEntity oldCompleted = saveSession(windowStart.minusSeconds(7200),
                CheckoutSessionStatus.COMPLETED);
        CheckoutSessionEntity recentExpired = saveSession(now.minusSeconds(3600),
                CheckoutSessionStatus.OPEN);

        assertEquals(1, subscriptionService.expireOldOpenCheckoutSessions(windowStart));

        assertEquals(CheckoutSessionStatus.EXPIRED,
                checkoutSessionRepository.findById(oldOpen.getId()).orElseThrow().getStatus());
        assertEquals(CheckoutSessionStatus.COMPLETED,
                checkoutSessionRepository.findById(oldCompleted.getId()).orElseThrow().getStatus());
        assertEquals(CheckoutSessionStatus.OPEN,
                checkoutSessionRepository.findById(recentExpired.getId()).orElseThrow().getStatus());
        assertEquals(0, subscriptionService.expireOldOpenCheckoutSessions(windowStart));
    }

    private CheckoutSessionEntity saveSession(Instant expiresAt, CheckoutSessionStatus status) {
        CheckoutSessionEntity session = new CheckoutSessionEntity();
        session.setId(UUID.randomUUID());
        session.setTenantId(UUID.randomUUID());
        session.setCustomerId(UUID.randomUUID());
        session.setPlanId(UUID.randomUUID());
        session.setPriceId(UUID.randomUUID());
        session.setStatus(status);
        session.setSuccessUrl("https://example.com/success");
        session.setCancelUrl("https://example.com/cancel");
        session.setExpiresAt(expiresAt);
        session.setCreatedAt(expiresAt.minusSeconds(1800));
        return checkoutSessionRepository.saveAndFlush(session);
    }
}
