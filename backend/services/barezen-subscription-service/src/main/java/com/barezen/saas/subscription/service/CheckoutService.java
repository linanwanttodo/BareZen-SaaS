package com.barezen.saas.subscription.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.client.CatalogCheckoutDetail;
import com.barezen.saas.subscription.client.CatalogClient;
import com.barezen.saas.subscription.client.CreatePaymentIntentCommand;
import com.barezen.saas.subscription.client.PaymentClient;
import com.barezen.saas.subscription.client.PaymentIntent;
import com.barezen.saas.subscription.web.CheckoutSessionPublicView;
import com.barezen.saas.subscription.web.CheckoutSessionView;
import com.barezen.saas.subscription.web.CompleteCheckoutSessionRequest;
import com.barezen.saas.subscription.web.PayCheckoutRequest;
import com.barezen.saas.subscription.web.PayCheckoutResponse;
import com.barezen.saas.subscription.web.RenewSubscriptionRequest;
import com.barezen.saas.subscription.web.SubscriptionView;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 托管结账公开流程编排。
 *
 * <p>金额与币种只取自目录服务；支付意图使用结账会话派生幂等键，重复支付直接返回
 * 首次创建的订阅。任一依赖调用失败返回 503，不伪造成功结果。</p>
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);
    private static final String PAYMENT_IDEMPOTENCY_PREFIX = "checkout-";
    private static final String PAYMENT_REQUIRES_CONFIRMATION = "REQUIRES_CONFIRMATION";
    private static final String PAYMENT_SUCCEEDED = "SUCCEEDED";
    private static final String DEFAULT_PAYMENT_DESCRIPTION = "托管结账支付";
    private static final int RECONCILE_BATCH_SIZE = 50;
    private static final Duration RECONCILE_WINDOW = Duration.ofDays(7);

    private final SubscriptionService subscriptionService;
    private final CatalogClient catalogClient;
    private final PaymentClient paymentClient;

    public CheckoutService(SubscriptionService subscriptionService,
                           CatalogClient catalogClient,
                           PaymentClient paymentClient) {
        this.subscriptionService = subscriptionService;
        this.catalogClient = catalogClient;
        this.paymentClient = paymentClient;
    }

    /**
     * 查询公开结账会话。已完成会话返回订阅 ID；过期或失效会话返回 409。
     */
    public CheckoutSessionPublicView findSession(UUID sessionId) {
        CheckoutSessionView session = subscriptionService.findCheckoutSessionById(sessionId);
        ensureDisplayable(session);
        boolean completed = CheckoutSessionStatus.COMPLETED.name().equals(session.status());
        CatalogCheckoutDetail detail = null;
        if (completed) {
            // 已完成会话只需要展示完成状态，目录不可用时降级为最小视图
            try {
                detail = catalogClient.findCheckoutDetail(session.tenantId(), session.planId(), session.priceId());
            } catch (BareZenException exception) {
                detail = null;
            }
        } else {
            detail = catalogClient.findCheckoutDetail(session.tenantId(), session.planId(), session.priceId());
        }
        String customerEmail = subscriptionService.findCustomerById(session.customerId()).email();
        String subscriptionId = null;
        if (completed) {
            subscriptionId = subscriptionService.findSubscriptionByCheckoutSessionId(session.id())
                    .map(SubscriptionView::id)
                    .map(UUID::toString)
                    .orElse(null);
        }
        return new CheckoutSessionPublicView(session.id(), session.status(), session.expiresAt(),
                customerEmail,
                detail == null ? "" : detail.productName(),
                detail == null ? "" : detail.planName(),
                detail == null ? 0L : detail.unitAmount(),
                detail == null ? "" : detail.currency(),
                detail == null ? "" : detail.billingInterval(),
                detail == null ? 0 : detail.intervalCount(),
                session.successUrl(), session.cancelUrl(), subscriptionId, session.completedAt());
    }

    /**
     * 支付并完成结账。已完成会话重复调用返回既有订阅，不再访问支付服务。
     */
    public PayCheckoutResponse pay(UUID sessionId, PayCheckoutRequest request) {
        CheckoutSessionView session = subscriptionService.findCheckoutSessionById(sessionId);
        CheckoutSessionStatus status = statusOf(session);
        if (status == CheckoutSessionStatus.COMPLETED) {
            SubscriptionView completed = subscriptionService
                    .findSubscriptionByCheckoutSessionId(sessionId)
                    .orElseThrow(CheckoutService::completedSessionWithoutSubscription);
            return new PayCheckoutResponse(completed.id().toString(), completed.status(),
                    session.successUrl());
        }
        if (status != CheckoutSessionStatus.OPEN) {
            throw sessionConflict("结账会话已失效");
        }
        subscriptionService.requireActiveCustomer(session.customerId());

        String provider = request == null || request.provider() == null
                || request.provider().isBlank() ? "manual"
                : request.provider().trim().toLowerCase(java.util.Locale.ROOT);
        String idempotencyKey = PAYMENT_IDEMPOTENCY_PREFIX + sessionId;
        Optional<PaymentIntent> existing = paymentClient.findByIdempotencyKey(
                session.tenantId(), idempotencyKey);
        if (existing.isPresent() && !provider.equals(existing.get().provider())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "结账会话已使用其他支付渠道",
                    Map.of("provider", "同一结账会话不能切换支付渠道"));
        }
        boolean alreadySucceeded = existing
                .map(intent -> PAYMENT_SUCCEEDED.equals(intent.status()))
                .orElse(false);
        boolean initiated = !"manual".equals(provider) && existing
                .map(intent -> intent.clientPayload() != null
                        && !intent.clientPayload().isBlank())
                .orElse(false);
        boolean expired = session.expiresAt() == null
                || !session.expiresAt().isAfter(Instant.now());
        if (expired && !alreadySucceeded && !initiated) {
            throw sessionConflict("结账会话已过期");
        }

        CatalogCheckoutDetail detail = catalogClient.findCheckoutDetail(
                session.tenantId(), session.planId(), session.priceId());
        if (!detail.active() && !alreadySucceeded && !initiated) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "商品当前不可购买", Map.of("active", "产品或套餐或价格非 ACTIVE"));
        }

        PaymentIntent intent = existing.orElseGet(() -> paymentClient.createIntent(
                new CreatePaymentIntentCommand(session.tenantId(), session.customerId(), null,
                        detail.unitAmount(), detail.currency(), DEFAULT_PAYMENT_DESCRIPTION,
                        idempotencyKey, provider)));
        if (!PAYMENT_SUCCEEDED.equals(intent.status()) && !"manual".equals(provider)) {
            String returnUrl = request == null || request.returnUrl() == null
                    || request.returnUrl().isBlank()
                    ? session.successUrl() : request.returnUrl().trim();
            if (returnUrl == null || returnUrl.isBlank()) {
                throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                        "请求参数不合法", Map.of("returnUrl", "渠道支付需要返回地址"));
            }
            String successUrl = returnUrl + (returnUrl.contains("?") ? "&" : "?")
                    + "paid=1&provider=" + provider;
            String cancelUrl = returnUrl + (returnUrl.contains("?") ? "&" : "?")
                    + "canceled=1&provider=" + provider;
            if (intent.clientPayload() == null || intent.clientPayload().isBlank()) {
                intent = paymentClient.initiateIntent(intent.id(), successUrl, cancelUrl);
            } else {
                intent = paymentClient.syncIntent(intent.id());
            }
            if (!PAYMENT_SUCCEEDED.equals(intent.status())) {
                return new PayCheckoutResponse(null, "PENDING", session.successUrl(),
                        provider, intent.clientPayload());
            }
        } else if (PAYMENT_REQUIRES_CONFIRMATION.equals(intent.status())) {
            try {
                intent = paymentClient.confirmIntent(intent.id(),
                        request == null ? null : request.providerReference());
            } catch (BareZenException exception) {
                // 并发确认可能已成功，重新读取后按最终状态继续
                if (exception.errorCode() != CommonErrorCode.INVALID_ARGUMENT) {
                    throw exception;
                }
                intent = paymentClient.findByIdempotencyKey(session.tenantId(), idempotencyKey)
                        .orElseThrow(() -> exception);
            }
        } else if (!PAYMENT_SUCCEEDED.equals(intent.status())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图当前状态不可支付",
                    Map.of("status", "只有待确认或已成功的支付可以继续"));
        }
        if (!PAYMENT_SUCCEEDED.equals(intent.status())) {
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "支付服务未返回成功状态", Map.of("service", "支付服务"));
        }

        CompleteCheckoutSessionRequest completeRequest = new CompleteCheckoutSessionRequest(
                paymentReferenceOf(request, intent), detail.billingInterval(),
                detail.intervalCount(), false);
        SubscriptionView subscription = expired
                ? subscriptionService.completePaidCheckoutSession(sessionId, completeRequest)
                : subscriptionService.completeCheckoutSession(sessionId, completeRequest);
        // 关联失败不影响已完成的支付与订阅，退款回退为按客户匹配
        try {
            paymentClient.linkSubscription(intent.id(), subscription.id());
        } catch (RuntimeException exception) {
            log.warn("支付意图关联订阅失败: paymentIntentId={}, subscriptionId={}",
                    intent.id(), subscription.id());
        }
        return new PayCheckoutResponse(subscription.id().toString(), subscription.status(),
                session.successUrl(), provider, null);
    }

    /**
     * 补偿对账：渠道回调已把支付记为成功、但买家没有回到结账页完成会话时补建订阅。
     *
     * <p>先把超出 7 天对账窗口的过期 OPEN 会话关闭为 EXPIRED，再按
     * (expiresAt, id) 游标逐批扫描窗口内的过期 OPEN 会话，旧弃单不会阻塞后续
     * 可补会话；单条失败只记录日志，留给下一轮或人工处理。</p>
     */
    public int reconcilePaidSessions() {
        Instant windowStart = Instant.now().minus(RECONCILE_WINDOW);
        subscriptionService.expireOldOpenCheckoutSessions(windowStart);
        int completed = 0;
        Instant cursorExpiresAt = Instant.EPOCH;
        UUID cursorId = new UUID(0L, 0L);
        while (true) {
            List<CheckoutSessionView> sessions = subscriptionService
                    .findExpiredOpenCheckoutSessions(windowStart, cursorExpiresAt, cursorId,
                            RECONCILE_BATCH_SIZE);
            if (sessions.isEmpty()) {
                break;
            }
            for (CheckoutSessionView session : sessions) {
                cursorExpiresAt = session.expiresAt();
                cursorId = session.id();
                try {
                    if (reconcileSession(session)) {
                        completed++;
                    }
                } catch (RuntimeException exception) {
                    log.warn("结账会话补偿对账失败: sessionId={}", session.id(), exception);
                }
            }
            if (sessions.size() < RECONCILE_BATCH_SIZE) {
                break;
            }
        }
        return completed;
    }

    private boolean reconcileSession(CheckoutSessionView session) {
        String idempotencyKey = PAYMENT_IDEMPOTENCY_PREFIX + session.id();
        Optional<PaymentIntent> intent = paymentClient.findByIdempotencyKey(
                session.tenantId(), idempotencyKey);
        if (intent.isEmpty() || !PAYMENT_SUCCEEDED.equals(intent.get().status())) {
            return false;
        }
        if (subscriptionService.findSubscriptionByCheckoutSessionId(session.id()).isPresent()) {
            return false;
        }
        CatalogCheckoutDetail detail = catalogClient.findCheckoutDetail(
                session.tenantId(), session.planId(), session.priceId());
        CompleteCheckoutSessionRequest request = new CompleteCheckoutSessionRequest(
                intent.get().id().toString(), detail.billingInterval(),
                detail.intervalCount(), false);
        SubscriptionView subscription = subscriptionService
                .completePaidCheckoutSession(session.id(), request);
        try {
            paymentClient.linkSubscription(intent.get().id(), subscription.id());
        } catch (RuntimeException exception) {
            log.warn("支付意图关联订阅失败: paymentIntentId={}, subscriptionId={}",
                    intent.get().id(), subscription.id());
        }
        return true;
    }

    /**
     * 内部完成结账：必须提供已成功、未占用、金额币种匹配的支付意图。
     *
     * <p>管理端不能再凭任意字符串创建订阅：没有真实付款就无法生成
     * PAID 账单与权益。</p>
     */
    public SubscriptionView completeCheckoutSession(UUID sessionId,
                                                   CompleteCheckoutSessionRequest request) {
        if (request == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("request", "请求体不能为空"));
        }
        CheckoutSessionView session = subscriptionService.findCheckoutSessionById(sessionId);
        if ("COMPLETED".equals(session.status())) {
            // 已完成的会话重复调用是幂等的：直接返回既有订阅，不再校验支付
            return subscriptionService.completeCheckoutSession(sessionId, request);
        }
        String paymentReference = SubscriptionRules.requirePaymentReference(
                request.paymentReference());
        UUID paymentIntentId;
        try {
            paymentIntentId = UUID.fromString(paymentReference);
        } catch (IllegalArgumentException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法",
                    Map.of("paymentReference", "支付引用必须是支付意图 ID"));
        }
        PaymentIntent intent = paymentClient.findById(paymentIntentId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.CONFLICT,
                        "支付意图不存在", Map.of("paymentReference", "支付意图不存在")));
        if (!PAYMENT_SUCCEEDED.equals(intent.status())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付未成功", Map.of("paymentReference", "只有已成功的支付可以完成结账"));
        }
        if (intent.subscriptionId() != null) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付意图已被使用",
                    Map.of("paymentReference", "该支付意图已用于结账或续费"));
        }
        if (intent.customerId() != null && !intent.customerId().equals(session.customerId())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付不属于该客户",
                    Map.of("paymentReference", "支付意图与结账客户不一致"));
        }
        CatalogCheckoutDetail detail = catalogClient.findCheckoutDetail(
                session.tenantId(), session.planId(), session.priceId());
        if (!detail.currency().equalsIgnoreCase(intent.currency())
                || detail.unitAmount() != intent.amount()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付金额或币种与当前价格不一致",
                    Map.of("paymentReference", "支付金额或币种不匹配"));
        }
        SubscriptionView subscription = subscriptionService.completeCheckoutSession(
                sessionId, request);
        try {
            paymentClient.linkSubscription(paymentIntentId, subscription.id());
        } catch (RuntimeException exception) {
            log.warn("结账支付意图关联订阅失败: paymentIntentId={}, subscriptionId={}",
                    paymentIntentId, subscription.id());
        }
        return subscription;
    }

    /**
     * 管理端续费：校验支付意图成功且金额币种与当前价格一致后再顺延周期。
     */
    public SubscriptionView renewSubscription(UUID subscriptionId,
                                             RenewSubscriptionRequest request) {
        if (request == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法", Map.of("request", "请求体不能为空"));
        }
        String paymentReference = SubscriptionRules.requirePaymentReference(
                request.paymentReference());
        UUID paymentIntentId;
        try {
            paymentIntentId = UUID.fromString(paymentReference);
        } catch (IllegalArgumentException exception) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    "请求参数不合法",
                    Map.of("paymentReference", "支付引用必须是支付意图 ID"));
        }
        PaymentIntent intent = paymentClient.findById(paymentIntentId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.CONFLICT,
                        "支付意图不存在",
                        Map.of("paymentReference", "支付意图不存在")));
        if (!PAYMENT_SUCCEEDED.equals(intent.status())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付未成功", Map.of("paymentReference", "只有已成功的支付可以续费"));
        }
        SubscriptionView subscription = subscriptionService.findSubscriptionById(subscriptionId);
        subscriptionService.requireActiveCustomer(subscription.customerId(), "停用客户不能续费");
        if (intent.customerId() != null
                && !intent.customerId().equals(subscription.customerId())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付不属于该客户",
                    Map.of("paymentReference", "支付意图与订阅客户不一致"));
        }
        CatalogCheckoutDetail detail = catalogClient.findCheckoutDetail(
                subscription.tenantId(), subscription.planId(), subscription.priceId());
        if (!detail.currency().equalsIgnoreCase(intent.currency())
                || detail.unitAmount() != intent.amount()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付金额或币种与当前价格不一致",
                    Map.of("paymentReference", "支付金额或币种不匹配"));
        }
        // 先原子占用支付意图再顺延周期：占用失败直接返回 409，
        // 周期、账单和权益都不会生效；已用于结账或历史续费的意图不可能再次续费
        paymentClient.claimForRenewal(paymentIntentId, subscriptionId);
        return subscriptionService.renewSubscription(subscriptionId, request);
    }

    private static void ensureDisplayable(CheckoutSessionView session) {
        CheckoutSessionStatus status = statusOf(session);
        if (status == CheckoutSessionStatus.COMPLETED) {
            return;
        }
        if (status == CheckoutSessionStatus.OPEN && session.expiresAt() != null
                && session.expiresAt().isAfter(Instant.now())) {
            return;
        }
        if (status == CheckoutSessionStatus.OPEN) {
            throw sessionConflict("结账会话已过期");
        }
        throw sessionConflict("结账会话已失效");
    }

    private static String paymentReferenceOf(PayCheckoutRequest request, PaymentIntent intent) {
        if (request != null && request.providerReference() != null
                && !request.providerReference().isBlank()) {
            return request.providerReference().trim();
        }
        return intent.id().toString();
    }

    private static CheckoutSessionStatus statusOf(CheckoutSessionView session) {
        try {
            return CheckoutSessionStatus.valueOf(session.status());
        } catch (IllegalArgumentException exception) {
            throw new BareZenException(CommonErrorCode.INTERNAL_ERROR, "结账会话状态异常");
        }
    }

    private static BareZenException sessionConflict(String message) {
        return new BareZenException(CommonErrorCode.CONFLICT, message,
                Map.of("status", message));
    }

    private static BareZenException completedSessionWithoutSubscription() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "结账会话已完成但缺少订阅记录", Map.of("id", "已完成会话缺少订阅记录"));
    }
}