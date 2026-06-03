package com.barezen.saas.subscription.subscription;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 订阅事件仓储。
 */
public interface SubscriptionEventRepository extends JpaRepository<SubscriptionEventEntity, UUID> {

    Optional<SubscriptionEventEntity> findFirstByTypeAndDetailOrderByCreatedAtAsc(
            SubscriptionEventType type, String detail);

    Optional<SubscriptionEventEntity> findFirstByTypeAndDetailStartingWithOrderByCreatedAtAsc(
            SubscriptionEventType type, String detailPrefix);
}
