package com.barezen.saas.subscription.subscription;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 支付引用占用仓储。
 */
public interface SubscriptionPaymentReferenceRepository
        extends JpaRepository<SubscriptionPaymentReferenceEntity, String> {
}
