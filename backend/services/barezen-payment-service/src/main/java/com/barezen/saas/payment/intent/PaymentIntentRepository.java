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
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 支付意图仓储。
 */
public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {

    /**
     * 幂等键在租户内唯一，查询必须携带租户。
     */
    Optional<PaymentIntentEntity> findByTenantIdAndIdempotencyKey(
            UUID tenantId, String idempotencyKey);

    Optional<PaymentIntentEntity> findByProviderReference(String providerReference);

    Page<PaymentIntentEntity> findByCustomerIdOrderByCreatedAtDesc(
            UUID customerId, Pageable pageable);

    long countByTenantId(UUID tenantId);

    long countByTenantIdAndStatus(UUID tenantId, PaymentIntentStatus status);

    /**
     * 按天与币种聚合支付意图数、成功数与成功金额。
     * 返回行依次为：日期、币种、意图数、成功数、成功金额。
     */
    @Query(value = "select cast(created_at as date) as summary_day, currency, count(*) as intent_count, "
            + "coalesce(sum(case when status = 'SUCCEEDED' then 1 else 0 end), 0) as succeeded_count, "
            + "coalesce(sum(case when status = 'SUCCEEDED' then amount else 0 end), 0) as succeeded_total "
            + "from payment_intents "
            + "where tenant_id = :tenantId "
            + "and created_at >= :from and created_at < :to "
            + "group by cast(created_at as date), currency "
            + "order by summary_day, currency", nativeQuery = true)
    List<Object[]> dailyTotals(@Param("tenantId") UUID tenantId,
                               @Param("from") Instant from,
                               @Param("to") Instant to);

    /**
     * 扫描已过确认窗口的待确认支付意图 ID，按过期时间升序。
     */
    @Query("select p.id from PaymentIntentEntity p "
            + "where p.status = :status and p.expiresAt < :now order by p.expiresAt asc")
    List<UUID> findDueIntentIds(@Param("status") PaymentIntentStatus status,
                                @Param("now") Instant now,
                                Pageable pageable);

    /**
     * 条件取消：只有仍处于待确认且已过期的行会被更新，返回受影响行数。
     * 状态判断由数据库完成，避免扫描与确认并发时把已成功的支付覆盖成取消。
     */
    @Modifying(clearAutomatically = true)
    @Query("update PaymentIntentEntity p set p.status = :canceled, p.updatedAt = :now "
            + "where p.id = :id and p.status = :expected and p.expiresAt < :now")
    int cancelExpiredIntent(@Param("id") UUID id,
                            @Param("expected") PaymentIntentStatus expected,
                            @Param("canceled") PaymentIntentStatus canceled,
                            @Param("now") Instant now);

    /**
     * 条件迁移状态：只更新仍处于期望状态的行，返回受影响行数。
     * 用于过期回收时把渠道已支付的意图记为成功。
     */
    @Modifying(clearAutomatically = true)
    @Query("update PaymentIntentEntity p set p.status = :to, p.updatedAt = :now "
            + "where p.id = :id and p.status = :expected")
    int transitionStatus(@Param("id") UUID id,
                         @Param("expected") PaymentIntentStatus expected,
                         @Param("to") PaymentIntentStatus to,
                         @Param("now") Instant now);

    /**
     * 悲观写锁读取支付意图，确认与退款时串行化同一笔支付。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentIntentEntity p where p.id = :id")
    Optional<PaymentIntentEntity> findByIdForUpdate(@Param("id") UUID id);
}