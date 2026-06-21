package com.barezen.saas.entitlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.service.EntitlementRules;
import com.barezen.saas.entitlement.service.RefundRevocationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 全额退款权益撤销单元测试。
 */
class RefundRevocationServiceTest {

    @Test
    void revokesActiveEntitlementsOnly() {
        CustomerEntitlementRepository repository = mock(CustomerEntitlementRepository.class);
        UUID customerId = UUID.randomUUID();
        CustomerEntitlementEntity first = new CustomerEntitlementEntity();
        CustomerEntitlementEntity second = new CustomerEntitlementEntity();
        when(repository.findByCustomerIdAndStatusForUpdate(customerId, EntitlementRules.STATUS_ACTIVE))
                .thenReturn(List.of(first, second));
        RefundRevocationService service = new RefundRevocationService(repository);

        int revoked = service.revokeActiveEntitlements(customerId);

        assertEquals(2, revoked);
        ArgumentCaptor<CustomerEntitlementEntity> captor =
                ArgumentCaptor.forClass(CustomerEntitlementEntity.class);
        verify(repository, times(2)).save(captor.capture());
        assertEquals(EntitlementRules.STATUS_REVOKED,
                captor.getAllValues().get(0).getStatus());
        verify(repository).findByCustomerIdAndStatusForUpdate(customerId,
                EntitlementRules.STATUS_ACTIVE);
    }

    @Test
    void expiredRowFallsToExpiredInsteadOfRevoked() {
        CustomerEntitlementRepository repository = mock(CustomerEntitlementRepository.class);
        UUID customerId = UUID.randomUUID();
        CustomerEntitlementEntity stale = new CustomerEntitlementEntity();
        stale.setId(UUID.randomUUID());
        stale.setStatus(EntitlementRules.STATUS_ACTIVE);
        stale.setPeriodStart(Instant.parse("2026-10-01T00:00:00Z"));
        stale.setPeriodEnd(Instant.parse("2026-11-01T00:00:00Z"));
        when(repository.findByCustomerIdAndStatusForUpdate(customerId, EntitlementRules.STATUS_ACTIVE))
                .thenReturn(List.of(stale));
        RefundRevocationService service = new RefundRevocationService(repository);

        int revoked = service.revokeActiveEntitlements(customerId);

        assertEquals(0, revoked);
        assertEquals(EntitlementRules.STATUS_EXPIRED, stale.getStatus());
    }

    @Test
    void noActiveEntitlementsDoesNothing() {
        CustomerEntitlementRepository repository = mock(CustomerEntitlementRepository.class);
        UUID customerId = UUID.randomUUID();
        when(repository.findByCustomerIdAndStatusForUpdate(any(), any())).thenReturn(List.of());
        RefundRevocationService service = new RefundRevocationService(repository);

        assertEquals(0, service.revokeActiveEntitlements(customerId));
        verify(repository, times(0)).save(any());
    }
}
