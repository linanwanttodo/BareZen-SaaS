package com.barezen.saas.subscription.checkout;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 结账会话仓储。
 */
public interface CheckoutSessionRepository extends JpaRepository<CheckoutSessionEntity, UUID> {

    /**
     * 悲观写锁读取结账会话，保证并发完成只创建一条订阅。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CheckoutSessionEntity s where s.id = :id")
    Optional<CheckoutSessionEntity> findByIdForUpdate(@Param("id") UUID id);

    /**
     * 已过期且未完成的结账会话，供支付成功后的补偿对账。
     */
    @Query("select s from CheckoutSessionEntity s "
            + "where s.status = :status and s.expiresAt < :now and s.createdAt > :createdAfter "
            + "order by s.expiresAt asc")
    List<CheckoutSessionEntity> findExpiredOpenSessions(@Param("status") CheckoutSessionStatus status,
                                                        @Param("now") Instant now,
                                                        @Param("createdAfter") Instant createdAfter,
                                                        Pageable pageable);
}
