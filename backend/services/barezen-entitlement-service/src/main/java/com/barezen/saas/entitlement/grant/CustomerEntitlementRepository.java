package com.barezen.saas.entitlement.grant;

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
 * 客户权益仓储。
 */
public interface CustomerEntitlementRepository
        extends JpaRepository<CustomerEntitlementEntity, UUID> {

    boolean existsByTenantIdAndCustomerIdAndFeatureCodeAndPeriodStart(
            UUID tenantId, UUID customerId, String featureCode, Instant periodStart);

    List<CustomerEntitlementEntity> findByCustomerIdOrderByPeriodStartDesc(UUID customerId);

    /**
     * 分页权益列表。同一周期的多功能行 periodStart 相同，追加主键升序保证跨页稳定。
     */
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.tenantId = :tenantId
              and e.customerId = :customerId
            order by e.periodStart desc, e.id asc
            """)
    Page<CustomerEntitlementEntity> findPageByTenantAndCustomer(
            @Param("tenantId") UUID tenantId,
            @Param("customerId") UUID customerId,
            Pageable pageable);

    List<CustomerEntitlementEntity> findByCustomerIdAndStatus(UUID customerId, String status);

    List<CustomerEntitlementEntity> findBySubscriptionIdAndStatus(
            UUID subscriptionId, String status);

    /**
     * 判断该订阅该周期是否已有权益行，用于重复投递与真实约束冲突的区分。
     */
    boolean existsBySubscriptionIdAndPeriodStart(UUID subscriptionId, Instant periodStart);

    Optional<CustomerEntitlementEntity> findBySubscriptionIdAndFeatureCodeAndPeriodStart(
            UUID subscriptionId, String featureCode, Instant periodStart);

    Optional<CustomerEntitlementEntity> findFirstBySubscriptionIdAndFeatureCodeOrderByPeriodStartDesc(
            UUID subscriptionId, String featureCode);

    Optional<CustomerEntitlementEntity>
            findFirstByCustomerIdAndFeatureCodeOrderByPeriodStartDesc(
                    UUID customerId, String featureCode);

    /**
     * 查询当前时刻落在周期内的有效权益，避免未来或过期周期遮蔽当前权益。
     */
    Optional<CustomerEntitlementEntity>
            findFirstByTenantIdAndCustomerIdAndFeatureCodeAndStatusAndPeriodStartLessThanEqualAndPeriodEndGreaterThanEqualOrderByPeriodStartDesc(
                    UUID tenantId, UUID customerId, String featureCode, String status,
                    Instant periodStart, Instant periodEnd);

    /**
     * 按存储状态查询当前时刻尚未到期的权益，过期行不会混入有效集合。
     * 排序必须稳定：同一订阅周期的权益行 periodStart 完全相同，
     * 只按周期起点排序时开放接口的内存分页会重复或漏行，因此追加主键升序。
     */
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.customerId = :customerId
              and e.status = :status
              and e.periodEnd >= :now
            order by e.periodStart desc, e.id asc
            """)
    List<CustomerEntitlementEntity> findEffectiveByCustomer(
            @Param("customerId") UUID customerId,
            @Param("status") String status,
            @Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.subscriptionId = :subscriptionId
              and e.status = :status
            """)
    List<CustomerEntitlementEntity> findBySubscriptionIdAndStatusForUpdate(
            @Param("subscriptionId") UUID subscriptionId,
            @Param("status") String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.customerId = :customerId
              and e.status = :status
            """)
    List<CustomerEntitlementEntity> findByCustomerIdAndStatusForUpdate(
            @Param("customerId") UUID customerId,
            @Param("status") String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.subscriptionId = :subscriptionId
              and e.featureCode = :featureCode
            order by e.periodStart desc
            """)
    List<CustomerEntitlementEntity> findBySubscriptionIdAndFeatureCodeForUpdate(
            @Param("subscriptionId") UUID subscriptionId,
            @Param("featureCode") String featureCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.subscriptionId = :subscriptionId
              and e.featureCode = :featureCode
              and e.periodStart = :periodStart
            """)
    Optional<CustomerEntitlementEntity> findForUpdateBySubscriptionAndFeatureAndPeriod(
            @Param("subscriptionId") UUID subscriptionId,
            @Param("featureCode") String featureCode,
            @Param("periodStart") Instant periodStart);

    /**
     * 悲观锁读取当前有效的权益行，扣减时使用。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.tenantId = :tenantId
              and e.customerId = :customerId
              and e.featureCode = :featureCode
              and e.status = :status
              and e.periodStart <= :now
              and e.periodEnd >= :now
            order by e.periodStart desc
            """)
    List<CustomerEntitlementEntity> findActiveForUpdate(
            @Param("tenantId") UUID tenantId,
            @Param("customerId") UUID customerId,
            @Param("featureCode") String featureCode,
            @Param("status") String status,
            @Param("now") Instant now);

    /**
     * 悲观锁读取客户功能对应的权益行，按周期起点倒序，扣减时使用。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from CustomerEntitlementEntity e
            where e.customerId = :customerId
              and e.featureCode = :featureCode
            order by e.periodStart desc
            """)
    List<CustomerEntitlementEntity> findAllForUpdate(
            @Param("customerId") UUID customerId,
            @Param("featureCode") String featureCode);
}