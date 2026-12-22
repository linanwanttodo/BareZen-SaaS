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
import com.barezen.saas.payment.provider.RefundOutcome;
import com.barezen.saas.payment.provider.ProviderCheckout;
import com.barezen.saas.payment.refund.RefundEntity;
import com.barezen.saas.payment.refund.RefundRepository;
import com.barezen.saas.payment.refund.RefundRetryPolicy;
import com.barezen.saas.payment.refund.RefundStatus;
import com.barezen.saas.payment.web.ConfirmPaymentIntentRequest;
import com.barezen.saas.payment.web.CreatePaymentIntentRequest;
import com.barezen.saas.payment.web.CreateRefundRequest;
import com.barezen.saas.payment.web.InitiatePaymentRequest;
import com.barezen.saas.payment.web.PaymentIntentView;
import com.barezen.saas.payment.web.RefundView;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    /** 单轮过期扫描上限；积压时由下一轮继续，避免一个事务持有过多行锁。 */
    private static final int EXPIRY_BATCH_SIZE = 200;

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(PaymentService.class);

    private final PaymentIntentRepository paymentIntentRepository;
    private final RefundRepository refundRepository;
    private final Map<String, PaymentProvider> paymentProviders;
    private final PaymentEventPublisher paymentEventPublisher;
    private final RefundStateService refundStateService;
    private final ReadCommittedQueries readCommitted;

    public PaymentService(PaymentIntentRepository paymentIntentRepository,
                          RefundRepository refundRepository,
                          Map<String, PaymentProvider> paymentProviders,
                          PaymentEventPublisher paymentEventPublisher,
                          RefundStateService refundStateService,
                          ReadCommittedQueries readCommitted) {
        this.paymentIntentRepository = paymentIntentRepository;
        this.refundRepository = refundRepository;
        this.paymentProviders = paymentProviders;
        this.paymentEventPublisher = paymentEventPublisher;
        this.refundStateService = refundStateService;
        this.readCommitted = readCommitted;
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
                .findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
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
        intent.setExpiresAt(now.plus(PaymentRules.INTENT_TTL));
        intent.setUpdatedAt(now);

        try {
            paymentIntentRepository.saveAndFlush(intent);
        } catch (DataIntegrityViolationException exception) {
            // 唯一约束冲突已中止当前事务，回查先落库的记录必须在独立事务执行
            PaymentIntentEntity raced = readCommitted.findRacedIntent(tenantId, idempotencyKey);
            if (raced == null) {
                throw invalid("idempotencyKey", "幂等键冲突，请重试");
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
     * 续费占用：只有尚未关联订阅的成功支付意图可以被占用。
     *
     * <p>与 {@link #linkSubscription} 不同，这里不把「已关联同一订阅」视为幂等成功：
     * 初次结账、历史续费都可能已经占用过该意图，重复占用必须返回 409，
     * 否则一次付款可以顺延多个周期。</p>
     */
    @Transactional
    public PaymentIntentView claimForRenewal(UUID paymentIntentId, UUID subscriptionId) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        UUID requiredSubscriptionId = requireId(subscriptionId, "subscriptionId");
        if (intent.getStatus() != PaymentIntentStatus.SUCCEEDED) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付未成功", java.util.Map.of("paymentIntentId", "只有已成功的支付可以续费"));
        }
        if (intent.getSubscriptionId() != null) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图已被使用",
                    java.util.Map.of("paymentIntentId", "该支付意图已用于结账或续费"));
        }
        intent.setSubscriptionId(requiredSubscriptionId);
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);
        return toView(intent);
    }

    /**
     * 租户统计：支付意图数、成功支付数与成功支付总额。
     */
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> tenantStats(UUID tenantId) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        long succeeded = paymentIntentRepository.countByTenantIdAndStatus(
                requiredTenantId, PaymentIntentStatus.SUCCEEDED);
        long total = paymentIntentRepository.countByTenantId(requiredTenantId);
        return java.util.Map.of("intents", total, "succeeded", succeeded);
    }

    /**
     * 近 N 天支付趋势，缺失日期补零。
     */
    @Transactional(readOnly = true)
    public java.util.List<com.barezen.saas.payment.web.PaymentTrendPoint> trends(
            UUID tenantId, int days) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        int safeDays = Math.min(Math.max(days, 1), 90);
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.LocalDate firstDay = today.minusDays(safeDays - 1L);
        Instant from = firstDay.atStartOfDay(zone).toInstant();
        Instant to = today.plusDays(1).atStartOfDay(zone).toInstant();
        java.util.Map<String, java.util.Map<java.time.LocalDate,
                com.barezen.saas.payment.web.PaymentTrendPoint>> byCurrency =
                new java.util.TreeMap<>();
        for (Object[] row : paymentIntentRepository.dailyTotals(requiredTenantId, from, to)) {
            java.time.LocalDate day = toLocalDate(row[0]);
            String currency = row[1] == null ? "CNY" : row[1].toString();
            byCurrency.computeIfAbsent(currency, ignored -> new java.util.HashMap<>())
                    .put(day, new com.barezen.saas.payment.web.PaymentTrendPoint(day,
                            currency,
                            ((Number) row[2]).longValue(),
                            ((Number) row[3]).longValue(),
                            ((Number) row[4]).longValue()));
        }
        if (byCurrency.isEmpty()) {
            byCurrency.put("CNY", java.util.Map.of());
        }
        java.util.List<com.barezen.saas.payment.web.PaymentTrendPoint> series =
                new java.util.ArrayList<>(safeDays * byCurrency.size());
        for (java.util.Map.Entry<String, java.util.Map<java.time.LocalDate,
                com.barezen.saas.payment.web.PaymentTrendPoint>> entry : byCurrency.entrySet()) {
            for (java.time.LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
                series.add(entry.getValue().getOrDefault(day,
                        new com.barezen.saas.payment.web.PaymentTrendPoint(day,
                                entry.getKey(), 0, 0, 0)));
            }
        }
        return series;
    }

    private static java.time.LocalDate toLocalDate(Object value) {
        if (value instanceof java.time.LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof java.time.OffsetDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        throw new IllegalStateException("无法识别的日期类型: " + value);
    }

    /**
     * 按 ID 查询支付意图。
     */
    @Transactional(readOnly = true)
    public PaymentIntentView findIntentById(UUID paymentIntentId) {
        return toView(requireIntent(paymentIntentId));
    }

    /**
     * 按租户与幂等键查询支付意图。
     */
    @Transactional(readOnly = true)
    public PaymentIntentView findIntentByIdempotencyKey(UUID tenantId, String rawIdempotencyKey) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        String idempotencyKey = PaymentRules.requireIdempotencyKey(rawIdempotencyKey);
        return paymentIntentRepository
                .findByTenantIdAndIdempotencyKey(requiredTenantId, idempotencyKey)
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
        if (!PaymentRules.canConfirm(intent.getStatus(), intent.getExpiresAt(), Instant.now())) {
            if (intent.getStatus() == PaymentIntentStatus.REQUIRES_CONFIRMATION) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "支付意图已过期", Map.of("expiresAt", "支付意图已超过确认窗口"));
            }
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
        String newReference = PaymentRules.normalizeProviderReference(
                checkout.providerReference());
        // 重复发起会覆盖渠道会话引用：旧会话可能已被支付，覆盖后回调找不到订单
        if (intent.getProviderReference() != null
                && !intent.getProviderReference().isBlank()
                && !intent.getProviderReference().equals(newReference)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付已发起", Map.of("intent", "已有渠道订单，不能重新发起"));
        }
        intent.setProviderReference(newReference);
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
        if (intent.getStatus() == PaymentIntentStatus.SUCCEEDED
                || intent.getStatus() == PaymentIntentStatus.PARTIALLY_REFUNDED
                || intent.getStatus() == PaymentIntentStatus.REFUNDED) {
            // 已入账的支付重复通知按幂等成功返回，避免渠道无限重试
            return toView(intent);
        }
        // 渠道异步通知不受确认窗口限制：本地定时任务按窗口取消后渠道仍可能实收，
        // 迟到通知必须把支付记回成功，否则已收款无法入账；用户取消同样不阻止入账
        if (intent.getStatus() != PaymentIntentStatus.REQUIRES_CONFIRMATION
                && intent.getStatus() != PaymentIntentStatus.CANCELED) {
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
        if (intent.getStatus() == PaymentIntentStatus.SUCCEEDED
                || intent.getStatus() == PaymentIntentStatus.PARTIALLY_REFUNDED
                || intent.getStatus() == PaymentIntentStatus.REFUNDED) {
            // 已入账或已退款是终态：渠道侧仍可能报 paid，不能回退状态或重发成功事件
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
     * 确认支付。只有待确认且未过确认窗口的支付可以确认，成功后发布支付成功事件。
     */
    @Transactional
    public PaymentIntentView confirmIntent(UUID paymentIntentId,
                                           ConfirmPaymentIntentRequest request) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        if (!PaymentRules.canConfirm(intent.getStatus(), intent.getExpiresAt(), Instant.now())) {
            if (intent.getStatus() == PaymentIntentStatus.REQUIRES_CONFIRMATION) {
                throw new BareZenException(CommonErrorCode.CONFLICT,
                        "支付意图已过期", Map.of("expiresAt", "支付意图已超过确认窗口"));
            }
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
     * 取消待确认的支付意图。已取消的重复请求按幂等成功返回；
     * 已成功的支付不能取消，退款走退款接口。
     */
    @Transactional
    public PaymentIntentView cancelIntent(UUID paymentIntentId) {
        PaymentIntentEntity intent = requireIntentForUpdate(paymentIntentId);
        if (intent.getStatus() == PaymentIntentStatus.CANCELED) {
            return toView(intent);
        }
        if (intent.getStatus() != PaymentIntentStatus.REQUIRES_CONFIRMATION) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "当前支付状态不能取消", Map.of("status", "只有待确认的支付可以取消"));
        }
        intent.setStatus(PaymentIntentStatus.CANCELED);
        intent.setUpdatedAt(Instant.now());
        paymentIntentRepository.save(intent);
        return toView(intent);
    }

    /**
     * 取消已超过确认窗口的待确认支付，返回实际取消条数。
     *
     * <p>逐条条件更新：扫描到确认之间存在并发窗口，只有数据库里仍是
     * REQUIRES_CONFIRMATION 且已过期的行才会被取消，已确认的支付不会被覆盖。</p>
     */
    @Transactional
    public int expireDueIntents() {
        Instant now = Instant.now();
        List<UUID> due = paymentIntentRepository.findDueIntentIds(
                PaymentIntentStatus.REQUIRES_CONFIRMATION, now,
                PageRequest.of(0, EXPIRY_BATCH_SIZE));
        int canceled = 0;
        for (UUID id : due) {
            // 取消前先向渠道对账：已扣款但回调丢失的支付必须记回成功，而不是被取消
            PaymentIntentEntity intent = paymentIntentRepository.findById(id).orElse(null);
            if (intent == null) {
                continue;
            }
            boolean paid = false;
            try {
                paid = requireProvider(intent.getProvider()).queryPaid(intent).orElse(false);
            } catch (RuntimeException exception) {
                // 渠道不可达时按未支付处理；回调仍可把 CANCELED 恢复为 SUCCEEDED
                log.warn("过期回收查询渠道失败，按未支付处理: intentId={}", id);
            }
            if (paid && paymentIntentRepository.transitionStatus(
                    id, PaymentIntentStatus.REQUIRES_CONFIRMATION,
                    PaymentIntentStatus.SUCCEEDED, now) > 0) {
                PaymentIntentEntity succeeded = paymentIntentRepository.findById(id).orElse(null);
                if (succeeded != null) {
                    paymentEventPublisher.publishIntentSucceeded(succeeded);
                }
                log.info("过期回收对账发现渠道已支付，记回成功: intentId={}", id);
                continue;
            }
            canceled += paymentIntentRepository.cancelExpiredIntent(
                    id, PaymentIntentStatus.REQUIRES_CONFIRMATION,
                    PaymentIntentStatus.CANCELED, now);
        }
        return canceled;
    }

    /**
     * 创建退款。先预占额度并落 PENDING，再调用渠道；渠道结果由状态机收敛。
     */
    public RefundView createRefund(UUID paymentIntentId, CreateRefundRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        long amount = PaymentRules.requireAmount(request.amount());
        String reason = PaymentRules.normalizeReason(request.reason());
        String idempotencyKey = PaymentRules.requireIdempotencyKey(request.idempotencyKey());

        RefundStateService.Reservation reservation = refundStateService.reserve(
                paymentIntentId, amount, reason, idempotencyKey);
        RefundEntity refund = reservation.refund();
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            return toView(refund);
        }
        if (refund.getStatus() == RefundStatus.UNKNOWN) {
            // 状态未知：不重放渠道请求，避免同一笔钱退两次；等待对账或人工处理
            log.warn("退款状态未知，拒绝重放渠道请求: refundId={}", refund.getId());
            return toView(refund);
        }

        PaymentIntentEntity intent = requireIntent(paymentIntentId);
        PaymentProvider provider = requireProvider(intent.getProvider());
        if (reservation.replayed()) {
            // 重放同一幂等键：先查询渠道，避免幂等键过期后重复退款
            try {
                Optional<RefundOutcome> existing = provider.queryRefund(intent, refund);
                if (existing.isPresent()) {
                    return applyRefundOutcome(intent, refund, existing.get());
                }
            } catch (RuntimeException exception) {
                log.warn("退款状态查询失败，等待对账: refundId={}", refund.getId());
                return toView(refundStateService.markPending(refund.getId(), null,
                        "渠道退款状态查询失败"));
            }
        }

        try {
            return applyRefundOutcome(intent, refund, provider.refund(intent, refund));
        } catch (BareZenException exception) {
            if (exception.errorCode() == CommonErrorCode.SERVICE_UNAVAILABLE) {
                return toView(refundStateService.markPending(refund.getId(), null,
                        exception.getMessage()));
            }
            return toView(refundStateService.markFailed(paymentIntentId, refund.getId(),
                    exception.getMessage(), true));
        } catch (RuntimeException exception) {
            return toView(refundStateService.markPending(refund.getId(), null,
                    "渠道退款状态未知"));
        }
    }

    /**
     * 对账单条 PENDING 退款：查询渠道最终状态，查无记录且超过等待期时幂等重试。
     */
    public void reconcileRefund(UUID refundId) {
        RefundEntity refund = refundRepository.findById(refundId).orElse(null);
        if (refund == null || refund.getStatus() != RefundStatus.PENDING) {
            return;
        }
        PaymentIntentEntity intent = requireIntent(refund.getPaymentIntentId());
        PaymentProvider provider = requireProvider(intent.getProvider());
        Optional<RefundOutcome> queried;
        try {
            queried = provider.queryRefund(intent, refund);
        } catch (RuntimeException exception) {
            log.warn("退款对账查询失败，稍后重试: refundId={}", refundId);
            refundStateService.markPending(refundId, null, "渠道退款状态查询失败");
            return;
        }
        if (queried.isPresent()) {
            if (queried.get().status() == RefundStatus.PENDING
                    && refund.getCreatedAt().isBefore(
                            Instant.now().minus(java.time.Duration.ofHours(24)))) {
                // 渠道长时间不给出结果：冻结额度而不是释放，否则同一笔钱可能退两次
                refundStateService.markUnknown(intent.getId(), refundId,
                        "渠道处理超时，需人工核对");
                return;
            }
            applyRefundOutcome(intent, refund, queried.get());
            return;
        }
        if (refund.getCreatedAt().isBefore(Instant.now().minus(
                java.time.Duration.ofHours(24)))) {
            refundStateService.markUnknown(intent.getId(), refundId,
                    "渠道退款状态未知，需人工核对");
            return;
        }
        if (refund.getRetryCount() >= RefundRetryPolicy.MAX_AUTO_RETRIES + 1) {
            refundStateService.markUnknown(intent.getId(), refundId,
                    "渠道退款状态未知，需人工核对");
            return;
        }
        try {
            applyRefundOutcome(intent, refund, provider.refund(intent, refund));
        } catch (BareZenException exception) {
            if (exception.errorCode() == CommonErrorCode.SERVICE_UNAVAILABLE) {
                refundStateService.markPending(refundId, null, exception.getMessage());
            } else {
                refundStateService.markFailed(intent.getId(), refundId,
                        exception.getMessage(), true);
            }
        } catch (RuntimeException exception) {
            refundStateService.markPending(refundId, null, "渠道退款状态未知");
        }
    }

    private RefundView applyRefundOutcome(PaymentIntentEntity intent, RefundEntity refund,
                                          RefundOutcome outcome) {
        return switch (outcome.status()) {
            case SUCCEEDED -> toView(refundStateService.finalizeSuccess(
                    intent.getId(), refund.getId(), outcome.providerReference()));
            case PENDING -> toView(refundStateService.markPending(
                    refund.getId(), outcome.providerReference(), null));
            case FAILED -> toView(refundStateService.markFailed(
                    intent.getId(), refund.getId(), "渠道退款失败", true));
            case UNKNOWN -> toView(refundStateService.markUnknown(
                    intent.getId(), refund.getId(), "渠道退款状态未知，需人工核对"));
        };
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
                intent.getExpiresAt(), intent.getUpdatedAt(), refundedAmount);
    }

    private static RefundView toView(RefundEntity refund) {
        return new RefundView(refund.getId(), refund.getTenantId(), refund.getPaymentIntentId(), refund.getAmount(),
                refund.getStatus().name(), refund.getReason(), refund.getLastError(),
                refund.getCreatedAt());
    }
}