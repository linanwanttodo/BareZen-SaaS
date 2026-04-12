package com.barezen.saas.payment.refund;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 退款仓储。
 */
public interface RefundRepository extends JpaRepository<RefundEntity, UUID> {

    Optional<RefundEntity> findByIdempotencyKey(String idempotencyKey);

    java.util.List<RefundEntity>
            findTop20ByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                    RefundStatus status, java.time.Instant now);

    @Query("select coalesce(sum(r.amount), 0) from RefundEntity r "
            + "where r.paymentIntentId = :paymentIntentId and r.status = :status")
    long sumAmountByPaymentIntentIdAndStatus(@Param("paymentIntentId") UUID paymentIntentId,
                                             @Param("status") RefundStatus status);
}