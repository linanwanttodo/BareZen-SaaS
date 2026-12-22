package com.barezen.saas.subscription.subscription;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * 支付引用占用记录。
 *
 * <p>支付引用全局唯一：结账完成或续费前先写入，数据库主键保证同一支付意图
 * 不能被两个订阅使用；即使支付服务关联订阅失败，也不影响本地唯一占用。</p>
 */
@Entity
@Table(name = "subscription_payment_references")
public class SubscriptionPaymentReferenceEntity {

    @Id
    @Column(name = "payment_reference", nullable = false, length = 100)
    private String paymentReference;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "subscription_id", nullable = false)
    private UUID subscriptionId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public String getPaymentReference() {
        return paymentReference;
    }

    public void setPaymentReference(String paymentReference) {
        this.paymentReference = paymentReference;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
    }

    public UUID getSubscriptionId() {
        return subscriptionId;
    }

    public void setSubscriptionId(UUID subscriptionId) {
        this.subscriptionId = subscriptionId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
