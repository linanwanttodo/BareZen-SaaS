package com.barezen.saas.payment.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.payment.intent.PaymentIntentEntity;
import com.barezen.saas.payment.intent.PaymentIntentRepository;
import com.barezen.saas.payment.intent.PaymentIntentStatus;
import com.barezen.saas.payment.messaging.PaymentEventPublisher;
import com.barezen.saas.payment.provider.PaymentInitiation;
import com.barezen.saas.payment.provider.PaymentNotification;
import com.barezen.saas.payment.provider.PaymentProvider;
import com.barezen.saas.payment.provider.ProviderCheckout;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundStatus;
import com.barezen.saas.payment.web.ConfirmPaymentIntentRequest;
import com.barezen.saas.payment.web.CreatePaymentIntentRequest;
import com.barezen.saas.payment.web.CreateRefundRequest;
import com.barezen.saas.payment.web.InitiatePaymentRequest;
import com.barezen.saas.payment.web.PaymentIntentView;
import com.barezen.saas.payment.web.RefundView;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 支付意图与退款业务。
 */
@Service
public class PaymentService {

    private static final String DEFAULT_PROVIDER = "manual";
    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final PaymentIntentRepository paymentIntentRepository;
    private final RefundRepository refundRepository;
    private final Map<String, PaymentProvider> paymentProviders;
    private final PaymentEventPublisher paymentEventPublisher;
    private final RefundFailureRecorder refundFailureRecorder;
    private final RefundRegistrationService refundRegistrationService;

    public PaymentService(PaymentIntentRepository paymentIntentRepository,
                          RefundRepository refundRepository,
                          Map<String, PaymentProvider> paymentProviders,
                          PaymentEventPublisher paymentEventPublisher,
                          RefundFailureRecorder refundFailureRecorder,
                          RefundRegistrationService refundRegistrationService) {
        this.paymentIntentRepository = paymentIntentRepository;
        this.refundRepository = refundRepository;
        this.paymentProviders = paymentProviders;
        this.paymentEventPublisher = paymentEventPublisher;
        this.refundFailureRecorder = refundFailureRecorder;
        this.refundRegistrationService = refundRegistrationService;
    }

    /**
     * 创建支付意图。同一幂等键重复调用返回已有记录，金额或币种不同则冲突。
     */
    @Transactional
    public PaymentIntentView createIntent(CreatePaymentIntentRequest request) {
        UUID tenantId = requireId(request.tenantId(), "tenantId");
        UUID customerId = requireId(request.customerId(), "customerId");
        long amount = PaymentRules.requireAmount(request.amount());
        String currency = PaymentRules.requireCurrency(request.currency());
        String description = PaymentRules.normalizeDescription(request.description());
        String idempotencyKey = PaymentRules.requireIdempotencyKey(request.idempotencyKey());
        String provider = request.provider() == null || request.provider().isBlank()
                ? DEFAULT_PROVIDER : request.provider().trim().toLowerCase(java.util.Locale.ROOT);
        if (!paymentProviders.containsKey(provider)) {
            throw invalid("provider", "不支持的支付渠道");
        }

        PaymentIntentEntity existing = paymentIntentRepository
                .findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existing != null) {
            PaymentIntentEntity compatible = requireCompatible(existing, amount, currency);
            if (!compatible.getProvider().equals(provider)) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "幂等键已用于其他支付渠道",
                        Map.of("provider", "同一幂等键不能切换支付渠道"));
            }
            return toView(compatible);
        }

        Instant now = Instant.now();
        PaymentIntentEntity intent = new PaymentIntentEntity();
        intent.setId(UUID.randomUUID());
        intent.setTenantId(tenantId);
        intent.setCustomerId(customerId);
        intent.setSubscriptionId(request.subscriptionId());
        intent.setAmount(amount);
        intent.setCurrency(currency);
        intent.setStatus(PaymentIntentStatus.REQUIRES_CONFIRMATION);
        intent.setProvider(provider);
        intent.setDescription(description);
        intent.setIdempotencyKey(idempotencyKey);
        intent.setCreatedAt(now);
        intent.setUpdatedAt(now);

        try {
            paymentIntentRepository.saveAndFlush(intent);
        } catch (DataIntegrityViolationException exception) {
            // 并发请求同时写入同一幂等键时，返回先落库的记录
            PaymentIntentEntity raced = paymentIntentRepository
                    .findByIdempotencyKey(idempotencyKey).orElse(null);
            if (raced == null) {
                throw exception;
            }
            return toView(requireCompatible(raced, amount, currency));
        }
        return toView(intent);
    }

    /**
     * 结账完成后把支付意图关联到订阅；重复关联同一订阅幂等，冲突返回 409。
     */
    @Transactional
    public PaymentIntentView linkSubscription(UUID paymentIntentId, UUID subscriptionId) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        UUID requiredSubscriptionId = requireId(subscriptionId, "subscriptionId");
        if (intent.getSubscriptionId() == null) {
            intent.setSubscriptionId(requiredSubscriptionId);
            intent.setUpdatedAt(Instant.now());
            paymentIntentRepository.save(intent);
        } else if (!intent.getSubscriptionId().equals(requiredSubscriptionId)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图已关联其他订阅",
                    Map.of("subscriptionId", "支付意图已关联其他订阅"));
        }
        return toView(intent);
    }

    /**
     * 按 ID 查询支付意图。
     */
    @Transactional(readOnly = true)
    public PaymentIntentView findIntentById(UUID paymentIntentId) {
        return toView(requireIntent(paymentIntentId));
    }

    /**
     * 按幂等键查询支付意图。
     */
    @Transactional(readOnly = true)
    public PaymentIntentView findIntentByIdempotencyKey(String rawIdempotencyKey) {
        String idempotencyKey = PaymentRules.requireIdempotencyKey(rawIdempotencyKey);
        return paymentIntentRepository.findByIdempotencyKey(idempotencyKey)
                .map(this::toView)
                .orElseThrow(PaymentService::intentNotFound);
    }

    /**
     * 按客户分页列出支付意图，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<PaymentIntentView> listIntentsByCustomer(UUID customerId, int page, int size) {
        UUID requiredCustomerId = requireId(customerId, "customerId");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return toPage(paymentIntentRepository
                .findByCustomerIdOrderByCreatedAtDesc(requiredCustomerId,
                        PageRequest.of(Math.max(page, 0), safeSize)));
    }

    /**
     * 发起渠道支付，保存渠道引用与客户端跳转数据。
     */
    @Transactional
    public PaymentIntentView initiateIntent(UUID paymentIntentId, InitiatePaymentRequest request) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        PaymentProvider provider = requireProvider(intent.getProvider());
        if (!PaymentRules.canConfirm(intent.getStatus())) {
            throw invalid("status", "只有待确认的支付可以发起");
        }
        String successUrl = request == null || request.successUrl() == null
                ? "" : request.successUrl().trim();
        String cancelUrl = request == null || request.cancelUrl() == null
                ? "" : request.cancelUrl().trim();
        if (successUrl.isBlank() || cancelUrl.isBlank()) {
            throw invalid("successUrl", "跳转地址不能为空");
        }
        ProviderCheckout checkout = provider
                .createCheckout(intent, new PaymentInitiation(successUrl, cancelUrl))
                .orElseThrow(() -> invalid("provider", "该渠道不支持托管支付页"));
        intent.setProviderReference(PaymentRules.normalizeProviderReference(
                checkout.providerReference()));
        intent.setClientPayload(checkout.clientPayload());
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);
        return toView(intent);
    }

    /**
     * 渠道异步通知确认。identifier 为渠道侧订单号或会话号。
     *
     * <p>通知币种仅在渠道报文实际携带时可信（Stripe、微信）；
     * 支付宝异步通知不含币种，此时通知币种为占位值，不做币种比对。</p>
     */
    @Transactional
    public PaymentIntentView confirmByCallback(String provider, PaymentNotification notification) {
        if (notification == null) {
            throw invalid("notification", "渠道通知不能为空");
        }
        String normalized = provider == null ? "" : provider.trim().toLowerCase(
                java.util.Locale.ROOT);
        PaymentIntentEntity found = "stripe".equals(normalized)
                ? paymentIntentRepository.findByProviderReference(notification.reference())
                        .orElse(null)
                : findByIdentifier(notification.reference());
        if (found == null) {
            throw new BareZenException(CommonErrorCode.NOT_FOUND,
                    "支付意图不存在", Map.of("intent", "渠道通知对应的支付意图不存在"));
        }
        PaymentIntentEntity intent = requireIntentForUpdate(found.getId());
        if (!intent.getProvider().equals(normalized)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付渠道不匹配", Map.of("provider", "通知渠道与支付意图不一致"));
        }
        if (!intent.getCurrency().equalsIgnoreCase(notification.currency())
                && !notification.isCurrencyPlaceholder()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "回调金额与支付意图不一致",
                    Map.of("currency", "渠道实付币种与支付意图不一致"));
        }
        if (intent.getAmount() != notification.amount()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "回调金额与支付意图不一致",
                    Map.of("amount", "渠道实付金额与支付意图不一致"));
        }
        if (intent.getStatus() == PaymentIntentStatus.SUCCEEDED) {
            return toView(intent);
        }
        if (!PaymentRules.canConfirm(intent.getStatus())) {
            throw invalid("status", "当前支付状态不能确认");
        }
        intent.setStatus(PaymentIntentStatus.SUCCEEDED);
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);
        paymentEventPublisher.publishIntentSucceeded(intent);
        return toView(intent);
    }

    private PaymentIntentEntity findByIdentifier(String identifier) {
        try {
            return paymentIntentRepository.findById(UUID.fromString(identifier)).orElse(null);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /**
     * 查询渠道支付结果，已支付时完成确认并发布事件。
     */
    @Transactional
    public PaymentIntentView syncIntent(UUID paymentIntentId) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        if (intent.getStatus() == PaymentIntentStatus.SUCCEEDED) {
            return toView(intent);
        }
        PaymentProvider provider = requireProvider(intent.getProvider());
        boolean paid = provider.queryPaid(intent).orElse(false);
        if (!paid) {
            return toView(intent);
        }
        intent.setStatus(PaymentIntentStatus.SUCCEEDED);
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);
        paymentEventPublisher.publishIntentSucceeded(intent);
        return toView(intent);
    }

    /**
     * 确认支付。只有待确认的支付可以确认，成功后发布支付成功事件。
     */
    @Transactional
    public PaymentIntentView confirmIntent(UUID paymentIntentId,
                                           ConfirmPaymentIntentRequest request) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        if (!PaymentRules.canConfirm(intent.getStatus())) {
            throw invalid("status", "只有待确认的支付可以确认");
        }

        String requestedReference = request == null ? null
                : PaymentRules.normalizeProviderReference(request.providerReference());
        PaymentProvider provider = requireProvider(intent.getProvider());
        String providerReference = provider.confirm(intent, requestedReference);

        intent.setProviderReference(
                PaymentRules.normalizeProviderReference(providerReference));
        intent.setStatus(PaymentIntentStatus.SUCCEEDED);
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);

        // 事务提交后才发布事件，发布失败不影响已确认的支付结果
        paymentEventPublisher.publishIntentSucceeded(intent);
        return toView(intent);
    }

    /**
     * 创建退款。累计退款不得超过原金额，同一幂等键返回已有退款。
     */
    @Transactional
    public RefundView createRefund(UUID paymentIntentId, CreateRefundRequest request) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        long amount = PaymentRules.requireAmount(request.amount());
        String reason = PaymentRules.normalizeReason(request.reason());
        String idempotencyKey = PaymentRules.requireIdempotencyKey(request.idempotencyKey());

        RefundEntity existing = refundRepository.findByIdempotencyKey(idempotencyKey)
                .orElse(null);
        if (existing != null) {
            if (!existing.getPaymentIntentId().equals(intent.getId())
                    || existing.getAmount() != amount) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "幂等键已被使用",
                        Map.of("idempotencyKey", "该幂等键已用于其他退款或金额不一致"));
            }
            if (existing.getStatus() == RefundStatus.SUCCEEDED) {
                return toView(existing);
            }
        }

        if (!PaymentRules.canRefund(intent.getStatus())) {
            throw invalid("status", "只有已支付或部分退款的支付可以退款");
        }
        long refunded = refundRepository.sumAmountByPaymentIntentIdAndStatus(
                intent.getId(), RefundStatus.SUCCEEDED);
        if (amount > intent.getAmount() - refunded) {
            throw invalid("amount", "退款金额不能超过可退金额");
        }

        Instant now = Instant.now();
        RefundEntity refund;
        if (existing != null) {
            refund = existing;
        } else {
            refund = new RefundEntity();
            refund.setId(UUID.randomUUID());
            refund.setPaymentIntentId(intent.getId());
            refund.setAmount(amount);
            refund.setReason(reason);
            refund.setIdempotencyKey(idempotencyKey);
            refund.setCreatedAt(now);
        }

        refundRegistrationService.reserve(refund);
        try {
            requireProvider(intent.getProvider()).refund(intent, refund);
        } catch (RuntimeException exception) {
            String message = exception instanceof BareZenException bareZen
                    ? bareZen.getMessage() : "渠道退款失败";
            refundFailureRecorder.record(intent, refund.getId(), amount, reason,
                    idempotencyKey, message);
            if (exception instanceof BareZenException bareZen) {
                throw bareZen;
            }
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "退款渠道暂时不可用", Map.of("provider", intent.getProvider()), exception);
        }
        refund.setStatus(RefundStatus.SUCCEEDED);
        refund.setLastError(null);
        refund.setRetryCount(0);
        refund.setNextRetryAt(null);
        try {
            refundRepository.saveAndFlush(refund);
        } catch (DataIntegrityViolationException exception) {
            RefundEntity raced = refundRepository.findByIdempotencyKey(idempotencyKey)
                    .orElse(null);
            if (raced == null) {
                throw exception;
            }
            if (!raced.getPaymentIntentId().equals(intent.getId())
                    || raced.getAmount() != amount) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "幂等键已被使用",
                        Map.of("idempotencyKey", "该幂等键已用于其他退款或金额不一致"));
            }
            return toView(raced);
        }

        intent.setStatus(PaymentRules.refundedStatus(intent.getAmount(), refunded + amount));
        intent.setUpdatedAt(now);
        paymentIntentRepository.save(intent);
        paymentEventPublisher.publishRefundSucceeded(intent, refund, refunded + amount);
        return toView(refund);
    }

    /**
     * 按 ID 查询退款。
     */
    @Transactional(readOnly = true)
    public RefundView findRefundById(UUID refundId) {
        return refundRepository.findById(requireId(refundId, "refundId"))
                .map(PaymentService::toView)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "退款不存在", Map.of("id", "退款不存在")));
    }

    private PaymentIntentEntity requireIntent(UUID paymentIntentId) {
        return paymentIntentRepository.findById(requireId(paymentIntentId, "paymentIntentId"))
                .orElseThrow(PaymentService::intentNotFound);
    }

    private PaymentIntentEntity requireIntentForUpdate(UUID paymentIntentId) {
        return paymentIntentRepository.findByIdForUpdate(
                        requireId(paymentIntentId, "paymentIntentId"))
                .orElseThrow(PaymentService::intentNotFound);
    }

    private PaymentProvider requireProvider(String providerName) {
        PaymentProvider provider = paymentProviders.get(providerName);
        if (provider == null) {
            throw new BareZenException(CommonErrorCode.INTERNAL_ERROR, "支付渠道未配置");
        }
        return provider;
    }

    private static PaymentIntentEntity requireCompatible(PaymentIntentEntity intent,
                                                         long amount,
                                                         String currency) {
        if (intent.getAmount() != amount || !intent.getCurrency().equals(currency)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "幂等键已被使用",
                    Map.of("idempotencyKey", "该幂等键已用于不同金额或币种的支付"));
        }
        return intent;
    }

    private static UUID requireId(UUID id, String field) {
        if (id == null) {
            throw invalid(field, field + " 不能为空");
        }
        return id;
    }

    private static BareZenException intentNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "支付意图不存在", Map.of("id", "支付意图不存在"));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }

    private PaymentIntentView toView(PaymentIntentEntity intent) {
        return toView(intent, refundedAmount(intent.getId()));
    }

    private long refundedAmount(UUID paymentIntentId) {
        return refundRepository.sumAmountByPaymentIntentIdAndStatus(
                paymentIntentId, RefundStatus.SUCCEEDED);
    }

    private Page<PaymentIntentView> toPage(Page<PaymentIntentEntity> page) {
        var ids = page.getContent().stream().map(PaymentIntentEntity::getId).toList();
        Map<UUID, Long> refunded = new java.util.HashMap<>();
        if (!ids.isEmpty()) {
            for (Object[] row : refundRepository.sumAmountsByPaymentIntentIds(
                    ids, RefundStatus.SUCCEEDED)) {
                refunded.put((UUID) row[0], ((Number) row[1]).longValue());
            }
        }
        return page.map(intent -> toView(intent,
                refunded.getOrDefault(intent.getId(), 0L)));
    }

    private static PaymentIntentView toView(PaymentIntentEntity intent, long refundedAmount) {
        return new PaymentIntentView(intent.getId(), intent.getTenantId(),
                intent.getCustomerId(), intent.getSubscriptionId(), intent.getAmount(),
                intent.getCurrency(), intent.getStatus().name(), intent.getProvider(),
                intent.getClientPayload(), intent.getDescription(), intent.getCreatedAt(),
                intent.getUpdatedAt(), refundedAmount);
    }

    private static RefundView toView(RefundEntity refund) {
        return new RefundView(refund.getId(), refund.getPaymentIntentId(), refund.getAmount(),
                refund.getStatus().name(), refund.getReason(), refund.getLastError(),
                refund.getCreatedAt());
    }
}