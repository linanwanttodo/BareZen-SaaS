package com.barezen.saas.entitlement.messaging;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 订阅事件游标仓储。
 */
public interface SubscriptionEventCursorRepository
        extends JpaRepository<SubscriptionEventCursor, UUID> {

    /**
     * 只前进不后退：事件时间晚于已记录时间才更新，返回受影响行数。
     */
    @Modifying(clearAutomatically = true)
    @Query("update SubscriptionEventCursor c set c.updatedAt = :updatedAt "
            + "where c.subscriptionId = :subscriptionId and c.updatedAt < :updatedAt")
    int advance(@Param("subscriptionId") UUID subscriptionId,
                @Param("updatedAt") Instant updatedAt);
}
