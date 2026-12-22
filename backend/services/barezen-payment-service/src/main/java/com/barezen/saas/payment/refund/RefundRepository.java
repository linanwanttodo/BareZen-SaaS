package com.barezen.saas.payment.refund;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

/**
 * 退款仓储。
 */
public interface RefundRepository extends JpaRepository<RefundEntity, UUID> {

    Optional<RefundEntity> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);

    java.util.List<RefundEntity>
            findTop20ByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                    RefundStatus status, java.time.Instant now);

    @Query("select coalesce(sum(r.amount), 0) from RefundEntity r "
            + "where r.paymentIntentId = :paymentIntentId and r.status = :status")
    long sumAmountByPaymentIntentIdAndStatus(@Param("paymentIntentId") UUID paymentIntentId,
                                             @Param("status") RefundStatus status);

    /**
     * 汇总多个状态的退款金额，用于把 PENDING 预占计入可退余额。
     */
    @Query("select coalesce(sum(r.amount), 0) from RefundEntity r "
            + "where r.paymentIntentId = :paymentIntentId and r.status in :statuses")
    long sumAmountByPaymentIntentIdAndStatusIn(
            @Param("paymentIntentId") UUID paymentIntentId,
            @Param("statuses") Collection<RefundStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefundEntity r where r.id = :id")
    Optional<RefundEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("select r.paymentIntentId, coalesce(sum(r.amount), 0) from RefundEntity r "
            + "where r.paymentIntentId in :ids and r.status = :status "
            + "group by r.paymentIntentId")
    java.util.List<Object[]> sumAmountsByPaymentIntentIds(
            @Param("ids") java.util.Collection<UUID> ids,
            @Param("status") RefundStatus status);
}