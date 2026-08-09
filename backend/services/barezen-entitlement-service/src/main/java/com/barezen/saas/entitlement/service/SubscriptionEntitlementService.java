package com.barezen.saas.entitlement.service;

import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import com.barezen.saas.entitlement.plan.PlanFeatureEntity;
import com.barezen.saas.entitlement.plan.PlanFeatureRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 按订阅与套餐功能自动授予权益。
 *
 * <p>权益行带订阅归属：同一客户可同时持有多订阅，撤销与配额恢复只影响所属订阅。
 * 同一订阅、功能与周期起点只授予一次；续费为新周期创建新的权益行。</p>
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
     * 该订阅该周期是否已有权益行。用于重复投递与真实约束冲突的区分：
     * 唯一约束冲突只有能回查到同周期权益行时才算幂等重复。
     */
    @Transactional(readOnly = true)
    public boolean existsForSubscription(UUID subscriptionId, Instant periodStart) {
        if (subscriptionId == null || periodStart == null) {
            return false;
        }
        // 落库前会截断到微秒；回查必须用同样的精度，否则纳秒尾数会让等值查询落空
        return customerEntitlementRepository.existsBySubscriptionIdAndPeriodStart(
                subscriptionId, EntitlementRules.normalizeInstant(periodStart));
    }

    /**
     * 为订阅周期授予套餐绑定的全部功能，返回新增或重新激活的数量。
     */
    @Transactional
    public int grantForSubscription(UUID tenantId, UUID customerId, UUID subscriptionId,
                                    UUID planId, Instant rawPeriodStart, Instant rawPeriodEnd) {
        Instant periodStart = EntitlementRules.normalizeInstant(rawPeriodStart);
        Instant periodEnd = EntitlementRules.normalizeInstant(rawPeriodEnd);
        List<PlanFeatureEntity> planFeatures = planFeatureRepository
                .findByTenantIdAndPlanIdOrderByFeatureCodeAsc(tenantId, planId);
        if (planFeatures.isEmpty()) {
            return 0;
        }
        Instant now = Instant.now();
        int granted = 0;
        for (PlanFeatureEntity planFeature : planFeatures) {
            Optional<CustomerEntitlementEntity> existing = customerEntitlementRepository
                    .findForUpdateBySubscriptionAndFeatureAndPeriod(
                            subscriptionId, planFeature.getFeatureCode(), periodStart);
            if (existing.isPresent()) {
                // 已撤销的同周期权益不因重复投递的 created/renewed 事件复活
                continue;
            }
            customerEntitlementRepository.save(newEntitlement(tenantId, customerId,
                    subscriptionId, planFeature, periodStart, periodEnd, now));
            granted++;
        }
        log.info("订阅权益授予完成: customerId={}, subscriptionId={}, planId={}, granted={}",
                customerId, subscriptionId, planId, granted);
        return granted;
    }

    /**
     * 暂停恢复时按同一权益行续期：保留已用配额，只顺延周期并重新激活。
     *
     * <p>不新建 usedValue=0 的行，避免用户在同一个已付费周期内重复获得额度。</p>
     */
    @Transactional
    public int resumeForSubscription(UUID tenantId, UUID customerId, UUID subscriptionId,
                                     UUID planId, Instant rawPeriodStart, Instant rawPeriodEnd,
                                     Instant prePausePeriodStart) {
        Instant periodStart = EntitlementRules.normalizeInstant(rawPeriodStart);
        Instant periodEnd = EntitlementRules.normalizeInstant(rawPeriodEnd);
        Instant pauseAnchor = EntitlementRules.normalizeInstant(prePausePeriodStart);
        List<PlanFeatureEntity> planFeatures = planFeatureRepository
                .findByTenantIdAndPlanIdOrderByFeatureCodeAsc(tenantId, planId);
        if (planFeatures.isEmpty()) {
            return 0;
        }
        Instant now = Instant.now();
        int resumed = 0;
        for (PlanFeatureEntity planFeature : planFeatures) {
            // 暂停前的当前周期行必须保留：提前续费会产生多个周期行，
            // 只挑「最新」行会改错对象。恢复只处理与暂停前周期起点一致的行。
            List<CustomerEntitlementEntity> rows = customerEntitlementRepository
                    .findBySubscriptionIdAndFeatureCodeForUpdate(
                            subscriptionId, planFeature.getFeatureCode());
            Optional<CustomerEntitlementEntity> currentPeriod = rows.stream()
                    .filter(row -> row.getPeriodStart() != null
                            && row.getPeriodStart().equals(pauseAnchor))
                    .findFirst();
            if (currentPeriod.isEmpty()) {
                // 没有暂停前周期行：可能是首次授予或行已被退款撤销，按新周期新建
                customerEntitlementRepository.save(newEntitlement(tenantId, customerId,
                        subscriptionId, planFeature, periodStart, periodEnd, now));
                resumed++;
                continue;
            }
            CustomerEntitlementEntity entitlement = currentPeriod.get();
            if (EntitlementRules.STATUS_REVOKED.equals(entitlement.getStatus())) {
                // 全额退款撤销的权益不因重放的恢复事件复活
                log.warn("暂停恢复跳过已撤销权益: subscriptionId={}, featureCode={}",
                        subscriptionId, planFeature.getFeatureCode());
                continue;
            }
            entitlement.setPeriodStart(periodStart);
            entitlement.setPeriodEnd(periodEnd);
            entitlement.setLimitValue(planFeature.getLimitValue());
            entitlement.setStatus(EntitlementRules.statusFor(periodEnd, now));
            entitlement.setUpdatedAt(now);
            customerEntitlementRepository.save(entitlement);
            resumed++;
        }
        log.info("暂停恢复权益续期完成: customerId={}, subscriptionId={}, resumed={}",
                customerId, subscriptionId, resumed);
        return resumed;
    }

    private static CustomerEntitlementEntity newEntitlement(UUID tenantId, UUID customerId,
                                                            UUID subscriptionId,
                                                            PlanFeatureEntity planFeature,
                                                            Instant periodStart, Instant periodEnd,
                                                            Instant now) {
        CustomerEntitlementEntity entitlement = new CustomerEntitlementEntity();
        entitlement.setId(UUID.randomUUID());
        entitlement.setTenantId(tenantId);
        entitlement.setCustomerId(customerId);
        entitlement.setSubscriptionId(subscriptionId);
        entitlement.setFeatureCode(planFeature.getFeatureCode());
        entitlement.setLimitValue(planFeature.getLimitValue());
        entitlement.setUsedValue(0L);
        entitlement.setPeriodStart(periodStart);
        entitlement.setPeriodEnd(periodEnd);
        entitlement.setStatus(EntitlementRules.statusFor(periodEnd, now));
        entitlement.setCreatedAt(now);
        entitlement.setUpdatedAt(now);
        return entitlement;
    }
}
