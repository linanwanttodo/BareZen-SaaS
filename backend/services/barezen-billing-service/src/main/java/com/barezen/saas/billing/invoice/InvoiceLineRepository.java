package com.barezen.saas.billing.invoice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 账单明细仓储。
 */
public interface InvoiceLineRepository extends JpaRepository<InvoiceLineEntity, UUID> {

    List<InvoiceLineEntity> findByInvoiceIdOrderByCreatedAtAscIdAsc(UUID invoiceId);

    Optional<InvoiceLineEntity> findByIdAndInvoiceId(UUID id, UUID invoiceId);

    long countByInvoiceId(UUID invoiceId);
}