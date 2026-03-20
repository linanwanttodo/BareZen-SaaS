package com.barezen.saas.subscription.checkout;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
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
}
