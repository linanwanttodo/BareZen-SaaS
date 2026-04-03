package com.barezen.saas.entitlement.service;

import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.plan.PlanFeatureEntity;
import com.barezen.saas.entitlement.plan.PlanFeatureRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 按订阅与套餐功能自动授予权益。
 *
 * <p>同一客户、功能与周期起点只授予一次；续费会为新周期创建新的权益行。</p>
 */
@Service
public class SubscriptionEntitlementService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionEntitlementService.class);

    private final PlanFeatureRepository planFeatureRepository;
    private final CustomerEntitlementRepository customerEntitlementRepository;

    public SubscriptionEntitlementService(PlanFeatureRepository planFeatureRepository,
                                          CustomerEntitlementRepository customerEntitlementRepository) {
        this.planFeatureRepository = planFeatureRepository;
        this.customerEntitlementRepository = customerEntitlementRepository;
    }

    /**
     * 为订阅周期授予套餐绑定的全部功能，返回新增数量。
     */
    @Transactional
    public int grantForSubscription(UUID tenantId, UUID customerId, UUID planId,
                                    Instant periodStart, Instant periodEnd) {
        List<PlanFeatureEntity> planFeatures = planFeatureRepository
                .findByPlanIdOrderByFeatureCodeAsc(planId);
        if (planFeatures.isEmpty()) {
            return 0;
        }
        Instant now = Instant.now();
        int granted = 0;
        for (PlanFeatureEntity planFeature : planFeatures) {
            if (customerEntitlementRepository.existsByCustomerIdAndFeatureCodeAndPeriodStart(
                    customerId, planFeature.getFeatureCode(), periodStart)) {
                continue;
            }
            CustomerEntitlementEntity entitlement = new CustomerEntitlementEntity();
            entitlement.setId(UUID.randomUUID());
            entitlement.setTenantId(tenantId);
            entitlement.setCustomerId(customerId);
            entitlement.setFeatureCode(planFeature.getFeatureCode());
            entitlement.setLimitValue(planFeature.getLimitValue());
            entitlement.setUsedValue(0L);
            entitlement.setPeriodStart(periodStart);
            entitlement.setPeriodEnd(periodEnd);
            entitlement.setStatus(EntitlementRules.statusFor(periodEnd, now));
            entitlement.setCreatedAt(now);
            entitlement.setUpdatedAt(now);
            customerEntitlementRepository.save(entitlement);
            granted++;
        }
        log.info("订阅权益授予完成: customerId={}, planId={}, granted={}", customerId, planId,
                granted);
        return granted;
    }
}
