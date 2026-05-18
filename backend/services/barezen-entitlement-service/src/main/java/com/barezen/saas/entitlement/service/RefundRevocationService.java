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
                .findByCustomerIdAndStatus(customerId, EntitlementRules.STATUS_ACTIVE);
        Instant now = Instant.now();
        for (CustomerEntitlementEntity entitlement : active) {
            entitlement.setStatus(EntitlementRules.STATUS_REVOKED);
            entitlement.setUpdatedAt(now);
            customerEntitlementRepository.save(entitlement);
        }
        if (!active.isEmpty()) {
            log.info("撤销客户有效权益 {} 条: customerId={}", active.size(), customerId);
        }
        return active.size();
    }
}
