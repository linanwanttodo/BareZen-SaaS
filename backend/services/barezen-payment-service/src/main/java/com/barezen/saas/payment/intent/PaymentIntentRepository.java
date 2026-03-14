package com.barezen.saas.payment.intent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 支付意图仓储。
 */
public interface PaymentIntentRepository extends JpaRepository<PaymentIntentEntity, UUID> {

    Optional<PaymentIntentEntity> findByIdempotencyKey(String idempotencyKey);

    List<PaymentIntentEntity> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);
}