package com.barezen.saas.entitlement.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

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
    void pagedQueryFiltersByTenantAndStatus() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        CustomerEntitlementEntity active = entitlement(tenantId, "api_calls",
                now.minusSeconds(3600), now.plusSeconds(3600), now);

        when(customerEntitlementRepository.pageEffectiveByTenantAndCustomer(
                eq(tenantId), eq(customerId), eq(EntitlementRules.STATUS_ACTIVE),
                any(Instant.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(active)));

        Page<EntitlementView> views = service.pageEntitlementsForTenant(
                customerId, tenantId, 0, 20);

        assertEquals(1, views.getTotalElements());
        assertEquals("api_calls", views.getContent().get(0).featureCode());
        assertEquals(tenantId, views.getContent().get(0).tenantId());
    }

    @Test
    void pagedQueryReturnsEmptyForOtherTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        when(customerEntitlementRepository.pageEffectiveByTenantAndCustomer(
                eq(tenantId), eq(customerId), eq(EntitlementRules.STATUS_ACTIVE),
                any(Instant.class), any(PageRequest.class)))
                .thenReturn(Page.empty());

        Page<EntitlementView> views = service.pageEntitlementsForTenant(
                customerId, tenantId, 0, 20);

        assertTrue(views.isEmpty());
    }

    @Test
    void pagedQueryKeepsRepositoryOrder() {
        UUID tenantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        Instant now = Instant.now();
        CustomerEntitlementEntity later = entitlement(tenantId, "api_calls",
                now.minusSeconds(3600), now.plusSeconds(3600), now);
        CustomerEntitlementEntity earlier = entitlement(tenantId, "sso",
                now.minusSeconds(7200), now.plusSeconds(3600), now);

        when(customerEntitlementRepository.pageEffectiveByTenantAndCustomer(
                eq(tenantId), eq(customerId), eq(EntitlementRules.STATUS_ACTIVE),
                any(Instant.class), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(later, earlier)));

        Page<EntitlementView> views = service.pageEntitlementsForTenant(
                customerId, tenantId, 0, 20);

        assertEquals(2, views.getTotalElements());
        assertEquals("api_calls", views.getContent().get(0).featureCode());
        assertEquals("sso", views.getContent().get(1).featureCode());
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
