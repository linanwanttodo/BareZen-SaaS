package com.barezen.saas.subscription.subscription;

import com.barezen.saas.subscription.billing.BillingInterval;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * 订阅实体。
 */
@Entity
@Table(name = "subscriptions")
public class SubscriptionEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(name = "plan_id", nullable = false)
    private UUID planId;

    @Column(name = "price_id", nullable = false)
    private UUID priceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SubscriptionStatus status;

    @Column(name = "current_period_start", nullable = false)
    private Instant currentPeriodStart;

    @Column(name = "current_period_end", nullable = false)
    private Instant currentPeriodEnd;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "last_payment_reference", length = 100)
    private String lastPaymentReference;

    /**
     * 历史续费使用的支付引用，逗号分隔。同一支付不能重复延长周期。
     */
    @Column(name = "renewed_payment_references", length = 4000)
    private String renewedPaymentReferences;

    /**
     * 暂停时间点，恢复时用于顺延周期。非暂停状态为 null。
     */
    @Column(name = "paused_at")
    private Instant pausedAt;

    /**
     * 计费周期，决定续费按自然月还是自然年推算，创建时写入。
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "billing_interval", nullable = false, length = 10)
    private BillingInterval billingInterval;

    /**
     * 计费周期数量，创建时写入。
     */
    @Column(name = "interval_count", nullable = false)
    private int intervalCount;

    /**
     * 计费日锚点（起订日的日号）。续费按锚点恢复日号，避免月末起订后永久前移。
     */
    @Column(name = "billing_anchor_day", nullable = false)
    private int billingAnchorDay;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public void setTenantId(UUID tenantId) {
        this.tenantId = tenantId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public void setCustomerId(UUID customerId) {
        this.customerId = customerId;
    }

    public UUID getPlanId() {
        return planId;
    }

    public void setPlanId(UUID planId) {
        this.planId = planId;
    }

    public UUID getPriceId() {
        return priceId;
    }

    public void setPriceId(UUID priceId) {
        this.priceId = priceId;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public void setStatus(SubscriptionStatus status) {
        this.status = status;
    }

    public Instant getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    public void setCurrentPeriodStart(Instant currentPeriodStart) {
        this.currentPeriodStart = currentPeriodStart;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    public void setCurrentPeriodEnd(Instant currentPeriodEnd) {
        this.currentPeriodEnd = currentPeriodEnd;
    }

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }

    public void setCancelAtPeriodEnd(boolean cancelAtPeriodEnd) {
        this.cancelAtPeriodEnd = cancelAtPeriodEnd;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getCanceledAt() {
        return canceledAt;
    }

    public void setCanceledAt(Instant canceledAt) {
        this.canceledAt = canceledAt;
    }

    public String getLastPaymentReference() {
        return lastPaymentReference;
    }

    public void setLastPaymentReference(String lastPaymentReference) {
        this.lastPaymentReference = lastPaymentReference;
    }

    public String getRenewedWithPaymentReferences() {
        return renewedPaymentReferences;
    }

    public void setRenewedWithPaymentReferences(String renewedPaymentReferences) {
        this.renewedPaymentReferences = renewedPaymentReferences;
    }

    /**
     * 追加一条续费支付引用；引用以逗号分隔，超过列长时从头部丢弃最旧的记录。
     */
    public void addRenewedPaymentReference(String paymentReference) {
        if (paymentReference == null || paymentReference.isBlank()) {
            return;
        }
        String existing = renewedPaymentReferences == null ? "" : renewedPaymentReferences;
        String updated = existing.isEmpty() ? paymentReference : existing + "," + paymentReference;
        while (updated.length() > 4000) {
            int comma = updated.indexOf(',');
            if (comma < 0) {
                return;
            }
            updated = updated.substring(comma + 1);
        }
        renewedPaymentReferences = updated;
    }

    public Instant getPausedAt() {
        return pausedAt;
    }

    public void setPausedAt(Instant pausedAt) {
        this.pausedAt = pausedAt;
    }

    public BillingInterval getBillingInterval() {
        return billingInterval;
    }

    public void setBillingInterval(BillingInterval billingInterval) {
        this.billingInterval = billingInterval;
    }

    public int getIntervalCount() {
        return intervalCount;
    }

    public void setIntervalCount(int intervalCount) {
        this.intervalCount = intervalCount;
    }

    public int getBillingAnchorDay() {
        return billingAnchorDay;
    }

    public void setBillingAnchorDay(int billingAnchorDay) {
        this.billingAnchorDay = billingAnchorDay;
    }
}
