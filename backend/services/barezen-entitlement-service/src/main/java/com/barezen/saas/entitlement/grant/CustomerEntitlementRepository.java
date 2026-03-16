package com.barezen.saas.entitlement.grant;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 客户权益仓储。
 */
public interface CustomerEntitlementRepository
        extends JpaRepository<CustomerEntitlementEntity, UUID> {

    boolean existsByCustomerIdAndFeatureCodeAndPeriodStart(
            UUID customerId, String featureCode, Instant periodStart);

    List<CustomerEntitlementEntity> findByCustomerIdOrderByPeriodStartDesc(UUID customerId);

    Optional<CustomerEntitlementEntity>
            findFirstByCustomerIdAndFeatureCodeOrderByPeriodStartDesc(
                    UUID customerId, String featureCode);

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