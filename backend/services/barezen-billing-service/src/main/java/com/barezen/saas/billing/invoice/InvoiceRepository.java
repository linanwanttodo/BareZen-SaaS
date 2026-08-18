package com.barezen.saas.billing.invoice;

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
 * 账单仓储。
 */
public interface InvoiceRepository extends JpaRepository<InvoiceEntity, UUID> {

    Optional<InvoiceEntity> findByNumber(String number);

    long countByTenantId(UUID tenantId);

    long countByTenantIdAndStatus(UUID tenantId, InvoiceStatus status);

    @Query("select coalesce(sum(i.total), 0) from InvoiceEntity i "
            + "where i.tenantId = :tenantId and i.status = :status")
    long sumTotalByTenantIdAndStatus(@Param("tenantId") UUID tenantId,
                                     @Param("status") InvoiceStatus status);

    List<InvoiceEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    Page<InvoiceEntity> findByCustomerIdOrderByCreatedAtDesc(
            UUID customerId, Pageable pageable);

    /**
     * 开放 API 使用：按租户与客户分页，避免全量加载后在内存切片。
     */
    Page<InvoiceEntity> findByTenantIdAndCustomerIdOrderByCreatedAtDesc(
            UUID tenantId, UUID customerId, Pageable pageable);

    /**
     * 按订阅与周期查找账单，保证同一周期只生成一张。
     */
    Optional<InvoiceEntity> findFirstBySubscriptionIdAndPeriodStart(
            UUID subscriptionId, Instant periodStart);

    Optional<InvoiceEntity> findFirstByCustomerIdAndTotalAndStatusOrderByCreatedAtDesc(
            UUID customerId, long total, InvoiceStatus status);

    Optional<InvoiceEntity> findFirstBySubscriptionIdAndTotalAndStatusOrderByCreatedAtDesc(
            UUID subscriptionId, long total, InvoiceStatus status);

    /**
     * 该退款单号是否已冲正过账单，重复投递的退款事件按此幂等。
     */
    boolean existsByRefundedRefundId(UUID refundedRefundId);

    /**
     * 悲观写锁读取账单，明细修改、定稿与付款登记都在锁内串行执行。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InvoiceEntity i where i.id = :id")
    Optional<InvoiceEntity> findByIdForUpdate(@Param("id") UUID id);
}