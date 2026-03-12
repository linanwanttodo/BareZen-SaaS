package com.barezen.saas.subscription.subscription;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 订阅仓储。
 */
public interface SubscriptionRepository extends JpaRepository<SubscriptionEntity, UUID> {

    List<SubscriptionEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);
}
