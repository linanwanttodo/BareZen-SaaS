package com.barezen.saas.entitlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import com.barezen.saas.entitlement.service.SubscriptionEntitlementService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 订阅权益授予单元测试。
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
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-01T00:00:00Z");
        when(planFeatureRepository.findByPlanIdOrderByFeatureCodeAsc(planId))
                .thenReturn(List.of(planFeature("api_calls", 1000L), planFeature("sso", null)));
        when(customerEntitlementRepository.existsByCustomerIdAndFeatureCodeAndPeriodStart(
                customerId, "api_calls", start)).thenReturn(false);
        when(customerEntitlementRepository.existsByCustomerIdAndFeatureCodeAndPeriodStart(
                customerId, "sso", start)).thenReturn(false);

        int granted = service.grantForSubscription(
                UUID.randomUUID(), customerId, planId, start, end);

        assertEquals(2, granted);
        ArgumentCaptor<CustomerEntitlementEntity> captor =
                ArgumentCaptor.forClass(CustomerEntitlementEntity.class);
        verify(customerEntitlementRepository, times(2)).save(captor.capture());
        assertEquals(2, captor.getAllValues().size());
        assertEquals(start, captor.getAllValues().get(0).getPeriodStart());
        assertEquals(end, captor.getAllValues().get(0).getPeriodEnd());
        assertEquals(0L, captor.getAllValues().get(0).getUsedValue());
    }

    @Test
    void skipsExistingEntitlementForSamePeriod() {
        UUID planId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        when(planFeatureRepository.findByPlanIdOrderByFeatureCodeAsc(planId))
                .thenReturn(List.of(planFeature("api_calls", 1000L)));
        when(customerEntitlementRepository.existsByCustomerIdAndFeatureCodeAndPeriodStart(
                customerId, "api_calls", start)).thenReturn(true);

        int granted = service.grantForSubscription(
                UUID.randomUUID(), customerId, planId, start, start.plusSeconds(86400));

        assertEquals(0, granted);
        verify(customerEntitlementRepository, never()).save(any());
    }

    private static PlanFeatureEntity planFeature(String code, Long limit) {
        PlanFeatureEntity entity = new PlanFeatureEntity();
        entity.setFeatureCode(code);
        entity.setLimitValue(limit);
        return entity;
    }
}
