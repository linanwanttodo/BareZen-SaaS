package com.barezen.saas.subscription.checkout;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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
     * 已过期且未完成的结账会话，按 (expires_at, id) 有序游标分批读取。
     */
    @Query("select s from CheckoutSessionEntity s "
            + "where s.status = :status and s.expiresAt < :now and s.createdAt > :createdAfter "
            + "and (s.expiresAt > :afterExpiresAt "
            + "or (s.expiresAt = :afterExpiresAt and s.id > :afterId)) "
            + "order by s.expiresAt asc, s.id asc")
    List<CheckoutSessionEntity> findExpiredOpenSessionsAfter(
            @Param("status") CheckoutSessionStatus status,
            @Param("now") Instant now,
            @Param("createdAfter") Instant createdAfter,
            @Param("afterExpiresAt") Instant afterExpiresAt,
            @Param("afterId") UUID afterId,
            Pageable pageable);

    /**
     * 把超出对账窗口的过期 OPEN 会话关闭为 EXPIRED，避免弃单长期占用扫描。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CheckoutSessionEntity s set s.status = :expired "
            + "where s.status = :open and s.expiresAt < :cutoff")
    int expireOpenSessionsBefore(@Param("open") CheckoutSessionStatus open,
                                 @Param("expired") CheckoutSessionStatus expired,
                                 @Param("cutoff") Instant cutoff);
}
