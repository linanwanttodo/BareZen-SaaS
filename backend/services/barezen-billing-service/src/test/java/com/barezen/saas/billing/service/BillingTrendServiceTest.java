package com.barezen.saas.billing.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.invoice.InvoiceStatus;
import com.barezen.saas.billing.web.InvoiceTrendPoint;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 账单日趋势聚合。
 *
 * <p>缺失日期补零，作废账单不计入开票金额，其他租户数据不进入结果。</p>
 */
@SpringBootTest(properties = {
        "spring.profiles.active=dev",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.config.import=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.datasource.url=jdbc:h2:mem:billingtrend;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "management.server.port=0",
        "barezen.security.trust-incoming-trace-parent=false",
        "barezen.billing.events-enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false"
})
class BillingTrendServiceTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final java.util.concurrent.atomic.AtomicInteger NUMBER_SEQUENCE =
            new java.util.concurrent.atomic.AtomicInteger();

    @Autowired
    private BillingService billingService;

    @Autowired
    private InvoiceRepository invoiceRepository;

    @Test
    void aggregatesDailyTotalsAndExcludesVoidInvoices() {
        UUID tenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        LocalDate yesterday = today.minusDays(1);

        invoiceRepository.save(invoice(tenantId, today, 1000, 400, InvoiceStatus.OPEN));
        invoiceRepository.save(invoice(tenantId, today, 5000, 0, InvoiceStatus.VOID));
        invoiceRepository.save(invoice(tenantId, yesterday, 2000, 2000, InvoiceStatus.PAID));

        List<InvoiceTrendPoint> series = billingService.trends(tenantId, 2);

        assertEquals(2, series.size());
        InvoiceTrendPoint first = series.get(0);
        assertEquals(yesterday, first.day());
        assertEquals(1, first.invoiceCount());
        assertEquals(2000, first.invoicedTotal());
        assertEquals(2000, first.paidTotal());

        InvoiceTrendPoint second = series.get(1);
        assertEquals(today, second.day());
        assertEquals(2, second.invoiceCount());
        assertEquals(1000, second.invoicedTotal());
        assertEquals(400, second.paidTotal());
    }

    @Test
    void fillsMissingDaysWithZeros() {
        UUID tenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        invoiceRepository.save(invoice(tenantId, today, 300, 0, InvoiceStatus.OPEN));

        List<InvoiceTrendPoint> series = billingService.trends(tenantId, 5);

        assertEquals(5, series.size());
        assertEquals(today, series.get(4).day());
        assertEquals(0, series.get(0).invoiceCount());
        assertEquals(1, series.get(4).invoiceCount());
    }

    @Test
    void isIsolatedPerTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID otherTenantId = UUID.randomUUID();
        LocalDate today = LocalDate.now(ZONE);
        invoiceRepository.save(invoice(otherTenantId, today, 9000, 0, InvoiceStatus.OPEN));

        List<InvoiceTrendPoint> series = billingService.trends(tenantId, 1);

        assertEquals(1, series.size());
        assertFalse(series.get(0).invoiceCount() > 0);
        assertEquals(0, series.get(0).invoicedTotal());
    }

    @Test
    void clampsRequestedWindow() {
        assertEquals(1, billingService.trends(UUID.randomUUID(), 0).size());
        assertEquals(90, billingService.trends(UUID.randomUUID(), 365).size());
    }

    private static InvoiceEntity invoice(UUID tenantId, LocalDate day, long total,
                                         long amountPaid, InvoiceStatus status) {
        Instant createdAt = day.atTime(12, 0).atZone(ZONE).toInstant();
        InvoiceEntity entity = new InvoiceEntity();
        entity.setId(UUID.randomUUID());
        entity.setTenantId(tenantId);
        entity.setCustomerId(UUID.randomUUID());
        entity.setNumber("INV-T" + NUMBER_SEQUENCE.incrementAndGet());
        entity.setStatus(status);
        entity.setCurrency("CNY");
        entity.setSubtotal(total);
        entity.setTotal(total);
        entity.setAmountPaid(amountPaid);
        entity.setPeriodStart(createdAt);
        entity.setPeriodEnd(createdAt);
        entity.setDueAt(createdAt);
        entity.setCreatedAt(createdAt);
        entity.setUpdatedAt(createdAt);
        return entity;
    }
}
