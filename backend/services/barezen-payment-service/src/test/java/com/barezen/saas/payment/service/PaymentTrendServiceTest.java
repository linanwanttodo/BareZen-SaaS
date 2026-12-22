package com.barezen.saas.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.web.PaymentTrendPoint;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 支付日趋势聚合。
 *
 * <p>成功金额只统计 SUCCEEDED 状态，缺失日期补零，其他租户数据不进入结果。</p>
 */
@SpringBootTest(properties = {
        "spring.profiles.active=dev",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.config.import=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.datasource.url=jdbc:h2:mem:paymenttrend;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "management.health.rabbit.enabled=false",
        "management.endpoint.health.group.readiness.include=readinessState,db",
        "management.server.port=0",
        "barezen.payment.events-enabled=false",
        "barezen.security.trust-incoming-trace-parent=false"
})
class PaymentTrendServiceTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentIntentRepository paymentIntentRepository;

    @Test
    void aggregatesSucceededTotalsPerDay() {
        UUID tenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        LocalDate yesterday = today.minusDays(1);

        paymentIntentRepository.save(intent(tenantId, today, 1500, PaymentIntentStatus.SUCCEEDED));
        paymentIntentRepository.save(intent(tenantId, today, 500, PaymentIntentStatus.FAILED));
        paymentIntentRepository.save(intent(tenantId, yesterday, 800, PaymentIntentStatus.SUCCEEDED));

        List<PaymentTrendPoint> series = paymentService.trends(tenantId, 2);

        assertEquals(2, series.size());
        PaymentTrendPoint first = series.get(0);
        assertEquals(yesterday, first.day());
        assertEquals("CNY", first.currency());
        assertEquals(1, first.intentCount());
        assertEquals(1, first.succeededCount());
        assertEquals(800, first.succeededTotal());

        PaymentTrendPoint second = series.get(1);
        assertEquals(today, second.day());
        assertEquals("CNY", second.currency());
        assertEquals(2, second.intentCount());
        assertEquals(1, second.succeededCount());
        assertEquals(1500, second.succeededTotal());
    }

    @Test
    void fillsMissingDaysWithZeros() {
        UUID tenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        paymentIntentRepository.save(intent(tenantId, today, 100, PaymentIntentStatus.SUCCEEDED));

        List<PaymentTrendPoint> series = paymentService.trends(tenantId, 4);

        assertEquals(4, series.size());
        assertEquals(0, series.get(0).intentCount());
        assertEquals(1, series.get(3).intentCount());
    }

    @Test
    void separatesCurrenciesInTrends() {
        UUID tenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        paymentIntentRepository.save(intent(tenantId, today, 500, PaymentIntentStatus.SUCCEEDED,
                "CNY"));
        paymentIntentRepository.save(intent(tenantId, today, 1000, PaymentIntentStatus.SUCCEEDED,
                "USD"));

        List<PaymentTrendPoint> series = paymentService.trends(tenantId, 1);

        assertEquals(2, series.size());
        assertEquals("CNY", series.get(0).currency());
        assertEquals(500, series.get(0).succeededTotal());
        assertEquals("USD", series.get(1).currency());
        assertEquals(1000, series.get(1).succeededTotal());
    }

    @Test
    void clampsRequestedWindow() {
        assertEquals(1, paymentService.trends(UUID.randomUUID(), 0).size());
        assertEquals(90, paymentService.trends(UUID.randomUUID(), 365).size());
    }

    private static PaymentIntentEntity intent(UUID tenantId, LocalDate day, long amount,
                                              PaymentIntentStatus status) {
        return intent(tenantId, day, amount, status, "CNY");
    }

    private static PaymentIntentEntity intent(UUID tenantId, LocalDate day, long amount,
                                              PaymentIntentStatus status, String currency) {
        Instant createdAt = day.atTime(12, 0).atZone(ZONE).toInstant();
        PaymentIntentEntity entity = new PaymentIntentEntity();
        entity.setId(UUID.randomUUID());
        entity.setTenantId(tenantId);
        entity.setCustomerId(UUID.randomUUID());
        entity.setAmount(amount);
        entity.setCurrency(currency);
        entity.setStatus(status);
        entity.setProvider("mock");
        entity.setIdempotencyKey("idem-" + UUID.randomUUID());
        entity.setCreatedAt(createdAt);
        entity.setUpdatedAt(createdAt);
        return entity;
    }
}
