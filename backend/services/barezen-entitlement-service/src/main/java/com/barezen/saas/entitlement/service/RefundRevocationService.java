package com.barezen.saas.entitlement.service;

import com.barezen.saas.entitlement.grant.CustomerEntitlementEntity;
import com.barezen.saas.entitlement.grant.CustomerEntitlementRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 全额退款或订阅终止时撤销客户当前有效权益。
 *
 * <p>部分退款保留权益；撤销只修改状态，不删除历史记录。</p>
 */
@Service
public class RefundRevocationService {

    private static final Logger log = LoggerFactory.getLogger(RefundRevocationService.class);

    private final CustomerEntitlementRepository customerEntitlementRepository;

    public RefundRevocationService(CustomerEntitlementRepository customerEntitlementRepository) {
        this.customerEntitlementRepository = customerEntitlementRepository;
    }

    @Transactional
    public int revokeActiveEntitlements(UUID customerId) {
        List<CustomerEntitlementEntity> active = customerEntitlementRepository
                .findByCustomerIdAndStatusForUpdate(customerId, EntitlementRules.STATUS_ACTIVE);
        int revoked = revoke(active);
        if (revoked > 0) {
            log.info("撤销客户有效权益 {} 条: customerId={}", revoked, customerId);
        }
        return revoked;
    }

    /**
     * 按订阅撤销：只影响该订阅授予的权益，不触碰其他订阅与手工授权。
     */
    @Transactional
    public int revokeActiveEntitlementsBySubscription(UUID subscriptionId) {
        List<CustomerEntitlementEntity> active = customerEntitlementRepository
                .findBySubscriptionIdAndStatusForUpdate(
                        subscriptionId, EntitlementRules.STATUS_ACTIVE);
        int revoked = revoke(active);
        if (revoked > 0) {
            log.info("撤销订阅权益 {} 条: subscriptionId={}", revoked, subscriptionId);
        }
        return revoked;
    }

    private int revoke(List<CustomerEntitlementEntity> active) {
        Instant now = Instant.now();
        for (CustomerEntitlementEntity entitlement : active) {
            entitlement.setStatus(EntitlementRules.STATUS_REVOKED);
            entitlement.setUpdatedAt(now);
            customerEntitlementRepository.save(entitlement);
        }
        return active.size();
    }
}
