package com.barezen.saas.payment.intent;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 支付意图仓储。
 */
public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {

    Optional<PaymentIntentEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<PaymentIntentEntity> findByProviderReference(String providerReference);

    Page<PaymentIntentEntity> findByCustomerIdOrderByCreatedAtDesc(
            UUID customerId, Pageable pageable);

    List<PaymentIntentEntity> findByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(
            PaymentIntentStatus status, Instant now);

    /**
     * 悲观写锁读取支付意图，确认与退款时串行化同一笔支付。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentIntentEntity p where p.id = :id")
    Optional<PaymentIntentEntity> findByIdForUpdate(@Param("id") UUID id);
}