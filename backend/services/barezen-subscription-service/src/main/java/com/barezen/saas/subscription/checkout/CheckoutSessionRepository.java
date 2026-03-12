package com.barezen.saas.subscription.checkout;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 结账会话仓储。
 */
public interface CheckoutSessionRepository extends JpaRepository<CheckoutSessionEntity, UUID> {
}
