package com.barezen.saas.entitlement.messaging;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 订阅事件游标仓储。
 */
public interface SubscriptionEventCursorRepository
        extends JpaRepository<SubscriptionEventCursor, UUID> {

    /**
     * 悲观锁读取游标，串行化同一订阅的并发事件消费。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from SubscriptionEventCursor c where c.subscriptionId = :subscriptionId")
    Optional<SubscriptionEventCursor> findByIdForUpdate(@Param("subscriptionId") UUID subscriptionId);
}
