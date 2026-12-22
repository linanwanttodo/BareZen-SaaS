package com.barezen.saas.payment.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundRetryPolicy;
import com.barezen.saas.payment.refund.RefundStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 退款状态机。
 *
 * <p>先在独立事务中预占额度（PENDING），再调用渠道；渠道结果用独立事务落库。
 * 任何一步失败都不会丢失已预占的记录，由对账任务按渠道查询结果收敛。</p>
 */
@Service
public class RefundStateService {

    private static final Logger log = LoggerFactory.getLogger(RefundStateService.class);
    private static final int MAX_ERROR_LENGTH = 300;
    private static final long PENDING_RECHECK_SECONDS = 60;

    private final PaymentIntentRepository intentRepository;
    private final RefundRepository refundRepository;
    private final PaymentEventPublisher paymentEventPublisher;

    public RefundStateService(PaymentIntentRepository intentRepository,
                              RefundRepository refundRepository,
                              PaymentEventPublisher paymentEventPublisher) {
        this.intentRepository = intentRepository;
        this.refundRepository = refundRepository;
        this.paymentEventPublisher = paymentEventPublisher;
    }

    /**
     * 退款预占结果。replayed 表示使用已有幂等键，调用方应先查询渠道。
     */
    public record Reservation(RefundEntity refund, boolean replayed) {
    }

    /**
     * 在独立事务中预占退款额度：锁定支付意图、校验累计金额、写入 PENDING 记录。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Reservation reserve(UUID paymentIntentId, long amount, String reason,
                               String idempotencyKey) {
        PaymentIntentEntity intent = intentRepository.findByIdForUpdate(paymentIntentId)
                .orElseThrow(RefundStateService::intentNotFound);
        RefundEntity existing = refundRepository
                .findByTenantIdAndIdempotencyKey(intent.getTenantId(), idempotencyKey)
                .orElse(null);
        if (existing != null) {
            if (!existing.getPaymentIntentId().equals(paymentIntentId)
                    || existing.getAmount() != amount) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "幂等键已被使用",
                        Map.of("idempotencyKey", "该幂等键已用于其他退款或金额不一致"));
            }
            if (existing.getStatus() == RefundStatus.SUCCEEDED) {
                return new Reservation(existing, true);
            }
            if (existing.getStatus() == RefundStatus.UNKNOWN) {
                // 结果未知的退款不能凭重放键再次调用渠道，等待对账或人工核对
                return new Reservation(existing, true);
            }
            if (!PaymentRules.canRefund(intent.getStatus())) {
                existing.setLastError("支付状态不允许退款，停止重试");
                existing.setNextRetryAt(null);
                refundRepository.saveAndFlush(existing);
                throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                        "请求参数不合法",
                        Map.of("status", "只有已支付或部分退款的支付可以退款"));
            }
            if (existing.getStatus() == RefundStatus.FAILED) {
                // 失败记录不占额度，重试前必须重新核对剩余可退金额
                long reserved = refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                        paymentIntentId, List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING, RefundStatus.UNKNOWN));
                if (existing.getAmount() > intent.getAmount() - reserved) {
                    existing.setLastError("可退余额不足，停止重试");
                    existing.setNextRetryAt(null);
                    refundRepository.saveAndFlush(existing);
                    throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                            "请求参数不合法",
                            Map.of("amount", "退款金额不能超过可退金额"));
                }
            }
            existing.setStatus(RefundStatus.PENDING);
            existing.setLastError(null);
            existing.setNextRetryAt(Instant.now().plusSeconds(PENDING_RECHECK_SECONDS));
            refundRepository.saveAndFlush(existing);
            return new Reservation(existing, true);
        }

        // 新建退款同样要求支付已成功：未支付、已取消的意图没有可退资金
        if (!PaymentRules.canRefund(intent.getStatus())) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法",
                    Map.of("status", "只有已支付或部分退款的支付可以退款"));
        }
        long reserved = refundRepository.sumAmountByPaymentIntentIdAndStatusIn(
                paymentIntentId, List.of(RefundStatus.SUCCEEDED, RefundStatus.PENDING, RefundStatus.UNKNOWN));
        if (amount > intent.getAmount() - reserved) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("amount", "退款金额不能超过可退金额"));
        }

        Instant now = Instant.now();
        RefundEntity refund = new RefundEntity();
        refund.setId(UUID.randomUUID());
        refund.setTenantId(intent.getTenantId());
        refund.setPaymentIntentId(paymentIntentId);
        refund.setAmount(amount);
        refund.setReason(reason);
        refund.setIdempotencyKey(idempotencyKey);
        refund.setStatus(RefundStatus.PENDING);
        refund.setRetryCount(0);
        refund.setNextRetryAt(now.plusSeconds(PENDING_RECHECK_SECONDS));
        refund.setCreatedAt(now);
        refundRepository.saveAndFlush(refund);
        return new Reservation(refund, false);
    }

    /**
     * 渠道确认退款成功：更新退款与支付意图状态，并在同一事务内写退款成功事件。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RefundEntity finalizeSuccess(UUID paymentIntentId, UUID refundId,
                                        String providerReference) {
        PaymentIntentEntity intent = lockIntent(paymentIntentId);
        RefundEntity refund = lockRefund(refundId);
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            return refund;
        }
        refund.setStatus(RefundStatus.SUCCEEDED);
        refund.setProviderReference(providerReference);
        refund.setLastError(null);
        refund.setNextRetryAt(null);
        refund.setRetryCount(0);
        refundRepository.save(refund);

        long refunded = refundRepository.sumAmountByPaymentIntentIdAndStatus(
                paymentIntentId, RefundStatus.SUCCEEDED);
        intent.setStatus(PaymentRules.refundedStatus(intent.getAmount(), refunded));
        intent.setUpdatedAt(Instant.now());
        intentRepository.save(intent);
        paymentEventPublisher.publishRefundSucceeded(intent, refund, refunded);
        log.info("退款成功: refundId={}, refundedTotal={}", refundId, refunded);
        return refund;
    }

    /**
     * 渠道已受理但结果未定：保留 PENDING，等待对账任务继续查询。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RefundEntity markPending(UUID refundId, String providerReference, String error) {
        RefundEntity refund = lockRefund(refundId);
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            return refund;
        }
        refund.setStatus(RefundStatus.PENDING);
        if (providerReference != null && !providerReference.isBlank()) {
            refund.setProviderReference(providerReference);
        }
        if (error != null) {
            refund.setLastError(truncate(error));
            refund.setRetryCount(refund.getRetryCount() + 1);
        }
        refund.setNextRetryAt(Instant.now().plusSeconds(PENDING_RECHECK_SECONDS));
        refundRepository.save(refund);
        return refund;
    }

    /**
     * 渠道明确失败：记录失败与退避，发布失败事件；FAILED 不占可退额度，可安全重试。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RefundEntity markFailed(UUID paymentIntentId, UUID refundId, String error,
                                   boolean retryable) {
        PaymentIntentEntity intent = lockIntent(paymentIntentId);
        RefundEntity refund = lockRefund(refundId);
        if (refund.getStatus() == RefundStatus.SUCCEEDED
                || refund.getStatus() == RefundStatus.UNKNOWN) {
            return refund;
        }
        int attempts = refund.getRetryCount() + 1;
        refund.setRetryCount(attempts);
        refund.setStatus(RefundStatus.FAILED);
        refund.setLastError(truncate(error));
        refund.setNextRetryAt(retryable
                ? RefundRetryPolicy.nextRetryAt(attempts, Instant.now()).orElse(null)
                : null);
        refundRepository.save(refund);
        paymentEventPublisher.publishRefundFailed(intent, refund, refund.getLastError());
        log.warn("退款失败: refundId={}, attempts={}, error={}", refundId, attempts,
                refund.getLastError());
        return refund;
    }

    /**
     * 渠道结果未知（查询超时、查无记录超过等待期）：额度保持冻结，等待人工核对。
     *
     * <p>与明确失败不同，UNKNOWN 不释放可退额度、不发失败事件、不自动重试；
     * 否则渠道可能仍在处理，同一笔资金会被退两次。</p>
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public RefundEntity markUnknown(UUID paymentIntentId, UUID refundId, String error) {
        PaymentIntentEntity intent = lockIntent(paymentIntentId);
        RefundEntity refund = lockRefund(refundId);
        if (refund.getStatus() == RefundStatus.SUCCEEDED
                || refund.getStatus() == RefundStatus.UNKNOWN) {
            return refund;
        }
        refund.setStatus(RefundStatus.UNKNOWN);
        refund.setLastError(truncate(error));
        refund.setNextRetryAt(null);
        refundRepository.save(refund);
        log.error("退款结果未知，冻结额度等待人工核对: refundId={}, error={}",
                refundId, refund.getLastError());
        return refund;
    }

    private PaymentIntentEntity lockIntent(UUID paymentIntentId) {
        return intentRepository.findByIdForUpdate(paymentIntentId)
                .orElseThrow(RefundStateService::intentNotFound);
    }

    private RefundEntity lockRefund(UUID refundId) {
        return refundRepository.findByIdForUpdate(refundId)
                .orElseThrow(RefundStateService::refundNotFound);
    }

    private static String truncate(String error) {
        String safe = error == null || error.isBlank() ? "渠道退款失败" : error;
        return safe.length() <= MAX_ERROR_LENGTH ? safe : safe.substring(0, MAX_ERROR_LENGTH);
    }

    private static BareZenException intentNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "支付意图不存在", Map.of("id", "支付意图不存在"));
    }

    private static BareZenException refundNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "退款不存在", Map.of("id", "退款不存在"));
    }
}
