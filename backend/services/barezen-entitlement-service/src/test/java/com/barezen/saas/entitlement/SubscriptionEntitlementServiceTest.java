package com.barezen.saas.entitlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.plan.PlanFeatureEntity;
import com.barezen.saas.entitlement.plan.PlanFeatureRepository;
import com.barezen.saas.entitlement.service.EntitlementRules;
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 订阅权益授予与暂停恢复单元测试。
 */
class SubscriptionEntitlementServiceTest {

    private PlanFeatureRepository planFeatureRepository;
    private CustomerEntitlementRepository customerEntitlementRepository;
    private SubscriptionEntitlementService service;

    @BeforeEach
    void setUp() {
        planFeatureRepository = mock(PlanFeatureRepository.class);
        customerEntitlementRepository = mock(CustomerEntitlementRepository.class);
        service = new SubscriptionEntitlementService(planFeatureRepository,
                customerEntitlementRepository);
    }

    @Test
    void grantsEveryPlanFeatureForThePeriod() {
        UUID tenantId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-01T00:00:00Z");
        when(planFeatureRepository.findByTenantIdAndPlanIdOrderByFeatureCodeAsc(any(), any()))
                .thenReturn(List.of(planFeature("api_calls", 1000L), planFeature("sso", null)));
        when(customerEntitlementRepository
                .findForUpdateBySubscriptionAndFeatureAndPeriod(subscriptionId, "api_calls", start))
                .thenReturn(Optional.empty());
        when(customerEntitlementRepository
                .findForUpdateBySubscriptionAndFeatureAndPeriod(subscriptionId, "sso", start))
                .thenReturn(Optional.empty());

        int granted = service.grantForSubscription(
                tenantId, customerId, subscriptionId, planId, start, end);

        assertEquals(2, granted);
        ArgumentCaptor<CustomerEntitlementEntity> captor =
                ArgumentCaptor.forClass(CustomerEntitlementEntity.class);
        verify(customerEntitlementRepository, times(2)).save(captor.capture());
        assertEquals(2, captor.getAllValues().size());
        assertEquals(subscriptionId, captor.getAllValues().get(0).getSubscriptionId());
        assertEquals(start, captor.getAllValues().get(0).getPeriodStart());
        assertEquals(end, captor.getAllValues().get(0).getPeriodEnd());
        assertEquals(0L, captor.getAllValues().get(0).getUsedValue());
    }

    @Test
    void skipsExistingActiveEntitlementForSamePeriod() {
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        when(planFeatureRepository.findByTenantIdAndPlanIdOrderByFeatureCodeAsc(any(), any()))
                .thenReturn(List.of(planFeature("api_calls", 1000L)));
        CustomerEntitlementEntity existing = entitlement(EntitlementRules.STATUS_ACTIVE);
        when(customerEntitlementRepository
                .findForUpdateBySubscriptionAndFeatureAndPeriod(subscriptionId, "api_calls", start))
                .thenReturn(Optional.of(existing));

        int granted = service.grantForSubscription(
                UUID.randomUUID(), customerId, subscriptionId, planId, start,
                start.plusSeconds(86400));

        assertEquals(0, granted);
        verify(customerEntitlementRepository, never()).save(any());
    }

    @Test
    void doesNotReactivateRevokedEntitlementForSamePeriod() {
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-01T00:00:00Z");
        when(planFeatureRepository.findByTenantIdAndPlanIdOrderByFeatureCodeAsc(any(), any()))
                .thenReturn(List.of(planFeature("api_calls", 1000L)));
        CustomerEntitlementEntity revoked = entitlement(EntitlementRules.STATUS_REVOKED);
        when(customerEntitlementRepository
                .findForUpdateBySubscriptionAndFeatureAndPeriod(subscriptionId, "api_calls", start))
                .thenReturn(Optional.of(revoked));

        int granted = service.grantForSubscription(
                UUID.randomUUID(), customerId, subscriptionId, planId, start, end);

        assertEquals(0, granted);
        assertEquals(EntitlementRules.STATUS_REVOKED, revoked.getStatus());
        verify(customerEntitlementRepository, never()).save(revoked);
    }

    @Test
    void resumeKeepsUsedValueAndShiftsPeriod() {
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        // 周期锚定当前时间：恢复后的状态按周期结束时间与 now 计算，
        // 固定日期会在测试运行日期越过周期后把状态判为 EXPIRED。
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Instant oldStart = now.minus(java.time.Duration.ofDays(40));
        Instant newStart = now.minus(java.time.Duration.ofDays(1));
        Instant newEnd = now.plus(java.time.Duration.ofDays(30));
        when(planFeatureRepository.findByTenantIdAndPlanIdOrderByFeatureCodeAsc(any(), any()))
                .thenReturn(List.of(planFeature("api_calls", 1000L)));
        // 暂停期间权益行因周期到期被落定为 EXPIRED，恢复时必须重新激活且保留已用量
        CustomerEntitlementEntity existing = entitlement(EntitlementRules.STATUS_EXPIRED);
        existing.setUsedValue(900L);
        existing.setPeriodStart(oldStart);
        when(customerEntitlementRepository
                .findBySubscriptionIdAndFeatureCodeForUpdate(subscriptionId, "api_calls"))
                .thenReturn(List.of(existing));

        int resumed = service.resumeForSubscription(
                UUID.randomUUID(), customerId, subscriptionId, planId, newStart, newEnd,
                oldStart);

        assertEquals(1, resumed);
        assertEquals(900L, existing.getUsedValue());
        assertEquals(newStart, existing.getPeriodStart());
        assertEquals(newEnd, existing.getPeriodEnd());
        assertTrue(EntitlementRules.STATUS_ACTIVE.equals(existing.getStatus()));
    }

    @Test
    void resumeSkipsRevokedEntitlementInsteadOfReviving() {
        UUID customerId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        Instant pauseAnchor = Instant.parse("2026-11-01T00:00:00Z");
        Instant newStart = Instant.parse("2026-11-11T00:00:00Z");
        Instant newEnd = Instant.parse("2026-12-11T00:00:00Z");
        when(planFeatureRepository.findByTenantIdAndPlanIdOrderByFeatureCodeAsc(any(), any()))
                .thenReturn(List.of(planFeature("api_calls", 1000L)));
        CustomerEntitlementEntity refunded = entitlement(EntitlementRules.STATUS_REVOKED);
        refunded.setPeriodStart(pauseAnchor);
        when(customerEntitlementRepository
                .findBySubscriptionIdAndFeatureCodeForUpdate(subscriptionId, "api_calls"))
                .thenReturn(List.of(refunded));

        int resumed = service.resumeForSubscription(
                UUID.randomUUID(), customerId, subscriptionId, planId, newStart, newEnd,
                pauseAnchor);

        assertEquals(0, resumed);
        assertEquals(EntitlementRules.STATUS_REVOKED, refunded.getStatus());
        assertEquals(pauseAnchor, refunded.getPeriodStart(),
                "退款撤销的权益行不得被恢复事件改期或复活");
        verify(customerEntitlementRepository, never()).save(any());
    }

    @Test
    void duplicateLookupUsesMicrosecondPrecision() {
        UUID subscriptionId = UUID.randomUUID();
        Instant rawStart = Instant.parse("2026-11-01T00:00:00.303809756Z");
        Instant normalized = rawStart.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        when(customerEntitlementRepository
                .existsBySubscriptionIdAndPeriodStart(subscriptionId, normalized))
                .thenReturn(true);

        assertTrue(service.existsForSubscription(subscriptionId, rawStart));

        verify(customerEntitlementRepository)
                .existsBySubscriptionIdAndPeriodStart(subscriptionId, normalized);
    }

    private static CustomerEntitlementEntity entitlement(String status) {
        CustomerEntitlementEntity entity = new CustomerEntitlementEntity();
        entity.setId(UUID.randomUUID());
        entity.setStatus(status);
        entity.setUsedValue(0L);
        return entity;
    }

    private static PlanFeatureEntity planFeature(String code, Long limit) {
        PlanFeatureEntity entity = new PlanFeatureEntity();
        entity.setFeatureCode(code);
        entity.setLimitValue(limit);
        return entity;
    }
}
