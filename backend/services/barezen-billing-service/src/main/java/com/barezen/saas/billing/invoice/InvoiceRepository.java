package com.barezen.saas.billing.invoice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 账单仓储。
 */
public interface InvoiceRepository extends JpaRepository<InvoiceEntity, UUID> {

    Optional<InvoiceEntity> findByNumber(String number);

    List<InvoiceEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);
}