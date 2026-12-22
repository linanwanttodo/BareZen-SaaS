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

    /**
     * 累计实收金额：按已付金额求和，作废账单不计入。
     * 与趋势页的口径一致，部分付款的账单也计入。
     */
    @Query("select coalesce(sum(i.amountPaid), 0) from InvoiceEntity i "
            + "where i.tenantId = :tenantId and i.status <> :excluded "
            + "and i.currency = :currency")
    long sumAmountPaidByTenantIdExcludingStatusAndCurrency(@Param("tenantId") UUID tenantId,
                                                           @Param("excluded") InvoiceStatus excluded,
                                                           @Param("currency") String currency);

    /**
     * 按天聚合账单数、开票金额与已收金额，作废账单不计入开票金额。
     * 返回行依次为：日期、账单数、开票金额、已收金额。
     */
    @Query(value = "select cast(created_at as date) as summary_day, count(*) as invoice_count, "
            + "coalesce(sum(case when status <> 'VOID' then total else 0 end), 0) as invoiced_total, "
            + "coalesce(sum(amount_paid), 0) as paid_total "
            + "from invoices "
            + "where tenant_id = :tenantId and currency = 'CNY' "
            + "and created_at >= :from and created_at < :to "
            + "group by cast(created_at as date) order by summary_day", nativeQuery = true)
    List<Object[]> dailyTotals(@Param("tenantId") UUID tenantId,
                               @Param("from") Instant from,
                               @Param("to") Instant to);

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