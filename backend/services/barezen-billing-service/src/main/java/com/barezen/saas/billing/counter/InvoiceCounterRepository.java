package com.barezen.saas.billing.counter;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 账单编号计数器仓储。
 */
public interface InvoiceCounterRepository
        extends JpaRepository<InvoiceCounterEntity, String> {

    /**
     * 以悲观写锁读取期间计数器，保证同期间编号串行分配。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from InvoiceCounterEntity c where c.period = :period")
    Optional<InvoiceCounterEntity> findByPeriodForUpdate(@Param("period") String period);
}