package com.barezen.saas.entitlement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.barezen.saas.entitlement.feature.FeatureRepository;
import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.plan.PlanFeatureRepository;
import com.barezen.saas.entitlement.web.EntitlementView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 权益有效集合单元测试。
 *
 * <p>周期已过但存储状态仍为 ACTIVE 的行不计入有效权益。</p>
 */
class EntitlementServiceEffectiveSetTest {

    private CustomerEntitlementRepository customerEntitlementRepository;
    private EntitlementService service;

    @BeforeEach
    void setUp() {
        customerEntitlementRepository = mock(CustomerEntitlementRepository.class);
        service = new EntitlementService(mock(FeatureRepository.class),
                mock(PlanFeatureRepository.class), customerEntitlementRepository);
    }

    @Test
    void expiredRowIsNotPartOfEffectiveEntitlementSet() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        CustomerEntitlementEntity active = entitlement(tenantId, "api_calls",
                now.minusSeconds(3600), now.plusSeconds(3600), now);
        CustomerEntitlementEntity staleExpired = entitlement(tenantId, "sso",
                now.minusSeconds(7200), now.minusSeconds(3600), now);

        when(customerEntitlementRepository
                .findByCustomerIdAndStatusAndPeriodEndGreaterThanEqualOrderByPeriodStartDesc(
                        any(UUID.class), eq(EntitlementRules.STATUS_ACTIVE), any(Instant.class)))
                .thenReturn(List.of(active, staleExpired));

        List<EntitlementView> views = service.listEntitlementsForTenant(
                customerId, tenantId);

        assertEquals(1, views.size());
        assertEquals("api_calls", views.get(0).featureCode());
        assertTrue(EntitlementRules.STATUS_ACTIVE.equals(views.get(0).status()));
    }

    @Test
    void otherTenantRowsAreNotVisible() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        CustomerEntitlementEntity otherTenant = entitlement(
                UUID.randomUUID(), "api_calls", now.minusSeconds(3600),
                now.plusSeconds(3600), now);

        when(customerEntitlementRepository
                .findByCustomerIdAndStatusAndPeriodEndGreaterThanEqualOrderByPeriodStartDesc(
                        any(UUID.class), eq(EntitlementRules.STATUS_ACTIVE), any(Instant.class)))
                .thenReturn(List.of(otherTenant));

        assertTrue(service.listEntitlementsForTenant(customerId, tenantId).isEmpty());
    }

    @Test
    void keepsPeriodStartDescendingOrderFromRepository() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        CustomerEntitlementEntity later = entitlement(tenantId, "api_calls",
                now.minusSeconds(3600), now.plusSeconds(3600), now);
        CustomerEntitlementEntity earlier = entitlement(tenantId, "sso",
                now.minusSeconds(7200), now.plusSeconds(3600), now);

        when(customerEntitlementRepository
                .findByCustomerIdAndStatusAndPeriodEndGreaterThanEqualOrderByPeriodStartDesc(
                        any(UUID.class), eq(EntitlementRules.STATUS_ACTIVE), any(Instant.class)))
                .thenReturn(List.of(later, earlier));

        List<EntitlementView> views = service.listEntitlementsForTenant(customerId, tenantId);

        assertEquals(2, views.size());
        assertEquals("api_calls", views.get(0).featureCode());
        assertEquals("sso", views.get(1).featureCode());
    }

    private static CustomerEntitlementEntity entitlement(UUID tenantId, String featureCode,
                                                         Instant periodStart, Instant periodEnd,
                                                         Instant now) {
        CustomerEntitlementEntity entity = new CustomerEntitlementEntity();
        entity.setId(UUID.randomUUID());
        entity.setTenantId(tenantId);
        entity.setCustomerId(UUID.randomUUID());
        entity.setFeatureCode(featureCode);
        entity.setLimitValue(100L);
        entity.setUsedValue(0L);
        entity.setPeriodStart(periodStart);
        entity.setPeriodEnd(periodEnd);
        entity.setStatus(EntitlementRules.STATUS_ACTIVE);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return entity;
    }
}
