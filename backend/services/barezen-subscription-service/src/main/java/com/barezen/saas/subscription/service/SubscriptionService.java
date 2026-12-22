package com.barezen.saas.subscription.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.subscription.billing.BillingInterval;
import com.barezen.saas.subscription.messaging.SubscriptionEventPublisher;
import com.barezen.saas.subscription.checkout.CheckoutSessionEntity;
import com.barezen.saas.subscription.checkout.CheckoutSessionRepository;
import com.barezen.saas.subscription.checkout.CheckoutSessionStatus;
import com.barezen.saas.subscription.customer.CustomerEntity;
import com.barezen.saas.subscription.customer.CustomerRepository;
import com.barezen.saas.subscription.customer.CustomerStatus;
import com.barezen.saas.subscription.subscription.SubscriptionEntity;
import com.barezen.saas.subscription.subscription.SubscriptionEventEntity;
import com.barezen.saas.subscription.subscription.SubscriptionEventRepository;
import com.barezen.saas.subscription.subscription.SubscriptionEventType;
import com.barezen.saas.subscription.subscription.SubscriptionPaymentReferenceEntity;
import com.barezen.saas.subscription.subscription.SubscriptionPaymentReferenceRepository;
import com.barezen.saas.subscription.subscription.SubscriptionRepository;
import com.barezen.saas.subscription.subscription.SubscriptionStatus;
import com.barezen.saas.subscription.web.CancelSubscriptionRequest;
import com.barezen.saas.subscription.web.CheckoutSessionView;
import com.barezen.saas.subscription.web.CompleteCheckoutSessionRequest;
import com.barezen.saas.subscription.web.CreateCheckoutSessionRequest;
import com.barezen.saas.subscription.web.CreateCustomerRequest;
import com.barezen.saas.subscription.web.UpdateCustomerRequest;
import com.barezen.saas.subscription.web.CustomerView;
import com.barezen.saas.subscription.web.RenewSubscriptionRequest;
import com.barezen.saas.subscription.web.SubscriptionView;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户、结账会话与订阅业务。
 */
@Service
public class SubscriptionService {

    private static final Duration CHECKOUT_SESSION_TTL = Duration.ofMinutes(30);
    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final CustomerRepository customerRepository;
    private final CheckoutSessionRepository checkoutSessionRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionEventRepository subscriptionEventRepository;
    private final SubscriptionEventPublisher subscriptionEventPublisher;
    private final SubscriptionPaymentReferenceRepository paymentReferenceRepository;

    public SubscriptionService(CustomerRepository customerRepository,
                               CheckoutSessionRepository checkoutSessionRepository,
                               SubscriptionRepository subscriptionRepository,
                               SubscriptionEventRepository subscriptionEventRepository,
                               SubscriptionEventPublisher subscriptionEventPublisher,
                               SubscriptionPaymentReferenceRepository paymentReferenceRepository) {
        this.customerRepository = customerRepository;
        this.checkoutSessionRepository = checkoutSessionRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionEventRepository = subscriptionEventRepository;
        this.subscriptionEventPublisher = subscriptionEventPublisher;
        this.paymentReferenceRepository = paymentReferenceRepository;
    }

    /**
     * 创建客户。同一租户下邮箱唯一，重复返回冲突。
     */
    @Transactional
    public CustomerView createCustomer(CreateCustomerRequest request) {
        return createCustomerForTenant(request.tenantId(), request.email(), request.name(),
                request.externalRef());
    }

    /**
     * 在指定租户下创建客户。开放 API 的租户来自 API Key 上下文。
     */
    @Transactional
    public CustomerView createCustomerForTenant(UUID tenantId, String email, String name,
                                                String externalRef) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        String requiredEmail = SubscriptionRules.requireEmail(email);
        String requiredName = SubscriptionRules.requireName(name);
        String requiredExternalRef = SubscriptionRules.normalizeExternalRef(externalRef);
        if (customerRepository.existsByTenantIdAndEmail(requiredTenantId, requiredEmail)) {
            throw customerConflict();
        }

        Instant now = Instant.now();
        CustomerEntity customer = new CustomerEntity();
        customer.setId(UUID.randomUUID());
        customer.setTenantId(requiredTenantId);
        customer.setEmail(requiredEmail);
        customer.setName(requiredName);
        customer.setExternalRef(requiredExternalRef);
        customer.setStatus(CustomerStatus.ACTIVE);
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);

        try {
            customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException exception) {
            throw customerConflict();
        }
        return toView(customer);
    }

    /**
     * 租户统计：客户数、活跃客户数、订阅数与活跃订阅数。
     */
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> tenantStats(UUID tenantId) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        return java.util.Map.of(
                "customers", customerRepository.countByTenantId(requiredTenantId),
                "activeCustomers", customerRepository.countByTenantIdAndStatus(
                        requiredTenantId, CustomerStatus.ACTIVE),
                "subscriptions", subscriptionRepository.countByTenantId(requiredTenantId),
                "activeSubscriptions", subscriptionRepository.countByTenantIdAndStatus(
                        requiredTenantId, SubscriptionStatus.ACTIVE));
    }

    /**
     * 按 ID 查询客户。
     */
    @Transactional(readOnly = true)
    public CustomerView findCustomerById(UUID customerId) {
        return toView(requireCustomer(customerId));
    }

    /**
     * 按租户分页列出客户，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<CustomerView> listCustomers(UUID tenantId, int page, int size) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return customerRepository
                .findByTenantIdOrderByCreatedAtDesc(requiredTenantId,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(SubscriptionService::toView);
    }

    /**
     * 更新客户名称、外部引用与状态；状态缺省保持原值。
     */
    @Transactional
    public CustomerView updateCustomer(UUID customerId, UpdateCustomerRequest request) {
        // 行锁串行化并发更新：改名请求不能把同时发生的停用覆盖回 ACTIVE
        CustomerEntity customer = customerRepository.findByIdForUpdate(
                requireId(customerId, "customerId"))
                .orElseThrow(SubscriptionService::customerNotFound);
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        customer.setName(SubscriptionRules.requireName(request.name()));
        customer.setExternalRef(SubscriptionRules.normalizeExternalRef(request.externalRef()));
        if (request.status() != null && !request.status().isBlank()) {
            try {
                customer.setStatus(CustomerStatus.valueOf(
                        request.status().trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                throw invalid("status", "状态只能为 ACTIVE 或 DISABLED");
            }
        }
        customer.setUpdatedAt(Instant.now());
        customerRepository.save(customer);
        return toView(customer);
    }

    /**
     * 按租户与邮箱查询客户，邮箱按创建时的归一化规则处理。
     */
    @Transactional(readOnly = true)
    public CustomerView findCustomerByEmail(UUID tenantId, String rawEmail) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        String email = SubscriptionRules.requireEmail(rawEmail);
        return customerRepository.findByTenantIdAndEmail(requiredTenantId, email)
                .map(SubscriptionService::toView)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "客户不存在", Map.of("email", "客户不存在")));
    }

    /**
     * 创建结账会话，默认30分钟后过期。客户必须属于请求中的租户。
     */
    @Transactional
    public CheckoutSessionView createCheckoutSession(CreateCheckoutSessionRequest request) {
        return createCheckoutSessionForTenant(request.tenantId(), request.customerId(),
                request.planId(), request.priceId(), request.successUrl(), request.cancelUrl());
    }

    /**
     * 在指定租户下创建结账会话。开放 API 的租户来自 API Key 上下文。
     */
    @Transactional
    public CheckoutSessionView createCheckoutSessionForTenant(UUID tenantId, UUID customerId,
                                                              UUID planId, UUID priceId,
                                                              String successUrl,
                                                              String cancelUrl) {
        UUID requiredTenantId = requireId(tenantId, "tenantId");
        UUID requiredCustomerId = requireId(customerId, "customerId");
        UUID requiredPlanId = requireId(planId, "planId");
        UUID requiredPriceId = requireId(priceId, "priceId");
        CustomerEntity customer = requireCustomer(requiredCustomerId);
        if (!customer.getTenantId().equals(requiredTenantId)) {
            throw customerNotFound();
        }
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw new BareZenException(CommonErrorCode.CONFLICT, "客户已停用",
                    Map.of("status", "停用客户不能创建结账会话"));
        }
        String requiredSuccessUrl = SubscriptionRules.normalizeOptionalUrl(
                successUrl, "successUrl");
        String requiredCancelUrl = SubscriptionRules.normalizeOptionalUrl(
                cancelUrl, "cancelUrl");

        Instant now = Instant.now();
        CheckoutSessionEntity session = new CheckoutSessionEntity();
        session.setId(UUID.randomUUID());
        session.setTenantId(requiredTenantId);
        session.setCustomerId(requiredCustomerId);
        session.setPlanId(requiredPlanId);
        session.setPriceId(requiredPriceId);
        session.setStatus(CheckoutSessionStatus.OPEN);
        session.setSuccessUrl(requiredSuccessUrl);
        session.setCancelUrl(requiredCancelUrl);
        session.setExpiresAt(now.plus(CHECKOUT_SESSION_TTL));
        session.setCreatedAt(now);
        checkoutSessionRepository.saveAndFlush(session);
        return toView(session);
    }

    /**
     * 按 ID 查询结账会话。
     */
    @Transactional(readOnly = true)
    public CheckoutSessionView findCheckoutSessionById(UUID checkoutSessionId) {
        return toView(requireCheckoutSession(checkoutSessionId));
    }

    /**
     * 已过期但未完成的结账会话，按 (expiresAt, id) 游标分批读取，供支付成功后的补偿对账。
     */
    @Transactional(readOnly = true)
    public List<CheckoutSessionView> findExpiredOpenCheckoutSessions(
            Instant createdAfter, Instant afterExpiresAt, UUID afterId, int limit) {
        Instant threshold = createdAfter == null ? Instant.EPOCH : createdAfter;
        Instant cursorExpiresAt = afterExpiresAt == null ? Instant.EPOCH : afterExpiresAt;
        UUID cursorId = afterId == null ? new UUID(0L, 0L) : afterId;
        int size = limit < 1 ? 20 : Math.min(limit, 200);
        return checkoutSessionRepository
                .findExpiredOpenSessionsAfter(CheckoutSessionStatus.OPEN, Instant.now(), threshold,
                        cursorExpiresAt, cursorId, PageRequest.of(0, size))
                .stream()
                .map(SubscriptionService::toView)
                .toList();
    }

    /**
     * 关闭超出对账窗口的过期 OPEN 结账会话。
     */
    @Transactional
    public int expireOldOpenCheckoutSessions(Instant expiresBefore) {
        Instant cutoff = expiresBefore == null ? Instant.now() : expiresBefore;
        return checkoutSessionRepository.expireOpenSessionsBefore(
                CheckoutSessionStatus.OPEN, CheckoutSessionStatus.EXPIRED, cutoff);
    }

    /**
     * 完成结账会话并创建 ACTIVE 订阅。
     *
     * <p>同一会话重复完成时返回首次创建的订阅，不重复创建订阅与事件。</p>
     */
    @Transactional
    public SubscriptionView completeCheckoutSession(UUID checkoutSessionId,
                                                    CompleteCheckoutSessionRequest request) {
        return completeCheckoutSession(checkoutSessionId, request, false);
    }

    /**
     * 支付已成功时完成结账，允许会话在支付过程中过期。
     */
    @Transactional
    public SubscriptionView completePaidCheckoutSession(UUID checkoutSessionId,
                                                        CompleteCheckoutSessionRequest request) {
        return completeCheckoutSession(checkoutSessionId, request, true);
    }

    private SubscriptionView completeCheckoutSession(UUID checkoutSessionId,
                                                     CompleteCheckoutSessionRequest request,
                                                     boolean allowExpired) {
        CheckoutSessionEntity session = requireCheckoutSessionForUpdate(checkoutSessionId);
        if (session.getStatus() == CheckoutSessionStatus.COMPLETED) {
            return findSubscriptionOfCompletedSession(session.getId());
        }
        Instant now = Instant.now();
        if (session.getStatus() != CheckoutSessionStatus.OPEN) {
            throw invalid("status", "只有 OPEN 状态的结账会话可以完成");
        }
        if (!allowExpired
                && !SubscriptionRules.canComplete(session.getStatus(), session.getExpiresAt(),
                        now)) {
            throw invalid("expiresAt", "结账会话已过期");
        }

        if (!allowExpired) {
            CustomerEntity customer = requireCustomer(session.getCustomerId());
            if (customer.getStatus() != CustomerStatus.ACTIVE) {
                throw new BareZenException(CommonErrorCode.CONFLICT, "客户已停用",
                        Map.of("status", "停用客户不能完成结账"));
            }
        }
        String paymentReference = SubscriptionRules.requirePaymentReference(
                request.paymentReference());
        BillingInterval billingInterval = SubscriptionRules.parseBillingInterval(
                request.billingInterval());
        int intervalCount = SubscriptionRules.requireIntervalCount(request.intervalCount());

        SubscriptionEntity subscription = new SubscriptionEntity();
        subscription.setId(UUID.randomUUID());
        subscription.setTenantId(session.getTenantId());
        subscription.setCustomerId(session.getCustomerId());
        subscription.setPlanId(session.getPlanId());
        subscription.setPriceId(session.getPriceId());
        subscription.setStatus(request.isTrial()
                ? SubscriptionStatus.TRIALING : SubscriptionStatus.ACTIVE);
        subscription.setCurrentPeriodStart(now);
        subscription.setCurrentPeriodEnd(
                SubscriptionRules.periodEnd(now, billingInterval, intervalCount));
        subscription.setBillingInterval(billingInterval);
        subscription.setIntervalCount(intervalCount);
        subscription.setBillingAnchorDay(SubscriptionRules.anchorDay(now));
        subscription.setCancelAtPeriodEnd(false);
        // 结账使用的支付引用视为已消费：同一引用不能再用于续费
        subscription.setLastPaymentReference(paymentReference);
        subscription.addRenewedPaymentReference(paymentReference);
        subscription.setCreatedAt(now);
        subscription.setUpdatedAt(now);
        subscriptionRepository.saveAndFlush(subscription);
        claimPaymentReference(paymentReference, subscription.getTenantId(), subscription.getId(),
                now);

        session.setStatus(CheckoutSessionStatus.COMPLETED);
        session.setCompletedAt(now);
        session.setPaymentReference(paymentReference);
        checkoutSessionRepository.save(session);

        appendEvent(subscription.getId(), SubscriptionEventType.CREATED,
                checkoutSessionDetail(session.getId())
                        + (request.isTrial() ? ";trial=true" : ""));
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_CREATED,
                subscription, checkoutSessionDetail(session.getId())
                        + (request.isTrial() ? ";trial=true" : ""));
        return toView(subscription);
    }

    /**
     * 按结账会话查询已创建的订阅。会话尚未完成或缺少事件记录时返回空。
     */
    @Transactional(readOnly = true)
    public Optional<SubscriptionView> findSubscriptionByCheckoutSessionId(UUID checkoutSessionId) {
        UUID requiredSessionId = requireId(checkoutSessionId, "checkoutSessionId");
        return subscriptionEventRepository
                .findFirstByTypeAndDetailStartingWithOrderByCreatedAtAsc(
                        SubscriptionEventType.CREATED, checkoutSessionDetail(requiredSessionId))
                .flatMap(event -> subscriptionRepository.findById(event.getSubscriptionId()))
                .map(SubscriptionService::toView);
    }

    /**
     * 校验客户存在且处于启用状态，供结账支付前检查。
     */
    @Transactional(readOnly = true)
    public void requireActiveCustomer(UUID customerId) {
        requireActiveCustomer(customerId, "停用客户不能发起支付");
    }

    public void requireActiveCustomer(UUID customerId, String hint) {
        CustomerEntity customer = requireCustomer(customerId);
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw new BareZenException(CommonErrorCode.CONFLICT, "客户已停用",
                    Map.of("status", hint));
        }
    }

    /**
     * 按 ID 查询订阅。
     */
    @Transactional(readOnly = true)
    public SubscriptionView findSubscriptionById(UUID subscriptionId) {
        return toView(requireSubscription(subscriptionId));
    }

    /**
     * 按客户分页列出订阅，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<SubscriptionView> listSubscriptionsByCustomer(UUID customerId, int page,
                                                              int size) {
        UUID requiredCustomerId = requireId(customerId, "customerId");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return subscriptionRepository.findByCustomerIdOrderByCreatedAtDesc(requiredCustomerId,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(SubscriptionService::toView);
    }

    /**
     * 取消订阅。周期结束时取消只做标记，立即取消写入状态与时间并记录事件。
     */
    @Transactional
    public SubscriptionView cancelSubscription(UUID subscriptionId,
                                               CancelSubscriptionRequest request) {
        SubscriptionEntity subscription = requireSubscriptionForUpdate(subscriptionId);
        if (request == null || request.atPeriodEnd() == null) {
            throw invalid("atPeriodEnd", "atPeriodEnd 不能为空");
        }
        Instant now = Instant.now();
        if (request.atPeriodEnd()) {
            if (!SubscriptionRules.canScheduleCancel(subscription.getStatus())) {
                throw cancelConflict();
            }
            if (!subscription.isCancelAtPeriodEnd()) {
                subscription.setCancelAtPeriodEnd(true);
                subscription.setUpdatedAt(now);
                subscriptionRepository.save(subscription);
                appendEvent(subscription.getId(), SubscriptionEventType.CANCEL_SCHEDULED,
                        "cancelAtPeriodEnd=true");
                subscriptionEventPublisher.publish(
                        SubscriptionEventPublisher.EVENT_CANCEL_SCHEDULED, subscription,
                        "cancelAtPeriodEnd=true");
            }
            return toView(subscription);
        }

        if (subscription.getStatus() == SubscriptionStatus.CANCELED) {
            return toView(subscription);
        }
        if (!SubscriptionRules.canCancelNow(subscription.getStatus())) {
            throw cancelConflict();
        }
        subscription.setStatus(SubscriptionStatus.CANCELED);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCanceledAt(now);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.CANCELED, "immediate");
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_CANCELED,
                subscription, "immediate");
        return toView(subscription);
    }

    /**
     * 撤销周期结束时取消的计划。只有 ACTIVE 且已计划取消的订阅可以恢复。
     */
    @Transactional
    public SubscriptionView resumeSubscription(UUID subscriptionId) {
        SubscriptionEntity subscription = requireSubscriptionForUpdate(subscriptionId);
        requireActiveCustomer(subscription.getCustomerId(), "停用客户不能恢复订阅");
        if ((subscription.getStatus() == SubscriptionStatus.ACTIVE
                || subscription.getStatus() == SubscriptionStatus.TRIALING)
                && !subscription.isCancelAtPeriodEnd()) {
            return toView(subscription);
        }
        if (!SubscriptionRules.canResume(subscription.getStatus(),
                subscription.isCancelAtPeriodEnd())) {
            throw resumeConflict();
        }
        subscription.setCancelAtPeriodEnd(false);
        subscription.setUpdatedAt(Instant.now());
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.RESUMED,
                "cancelAtPeriodEnd=false");
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_RESUMED,
                subscription, "cancelAtPeriodEnd=false");
        return toView(subscription);
    }

    /**
     * 暂停订阅。只有 ACTIVE 订阅可以暂停；暂停期间周期冻结，
     * 恢复时以暂停时长顺延周期。试用中不允许暂停，避免试用无限延长。
     */
    @Transactional
    public SubscriptionView pauseSubscription(UUID subscriptionId) {
        SubscriptionEntity subscription = subscriptionRepository
                .findByIdForUpdate(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
        requireActiveCustomer(subscription.getCustomerId(), "停用客户不能暂停订阅");
        if (subscription.getStatus() == SubscriptionStatus.PAUSED) {
            return toView(subscription);
        }
        if (!SubscriptionRules.canPause(subscription.getStatus())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "当前订阅不能暂停",
                    Map.of("status", "只有 ACTIVE 订阅可以暂停"));
        }
        Instant now = Instant.now();
        subscription.setStatus(SubscriptionStatus.PAUSED);
        subscription.setPausedAt(now);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.PAUSED,
                "periodEnd=" + subscription.getCurrentPeriodEnd());
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_PAUSED,
                subscription, "periodEnd=" + subscription.getCurrentPeriodEnd());
        return toView(subscription);
    }

    /**
     * 从暂停恢复订阅。周期起点顺延暂停时长，保证计费周期完整。
     */
    @Transactional
    public SubscriptionView resumePausedSubscription(UUID subscriptionId) {
        SubscriptionEntity subscription = subscriptionRepository
                .findByIdForUpdate(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
        if (subscription.getStatus() != SubscriptionStatus.PAUSED) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "当前订阅不在暂停状态",
                    Map.of("status", "只有 PAUSED 订阅可以恢复"));
        }
        requireActiveCustomer(subscription.getCustomerId(), "停用客户不能恢复订阅");
        Instant now = Instant.now();
        Duration paused = subscription.getPausedAt() == null
                ? Duration.ZERO : Duration.between(subscription.getPausedAt(), now);
        String prePausePeriodStart = subscription.getCurrentPeriodStart() == null
                ? "" : subscription.getCurrentPeriodStart().toString();
        if (subscription.getCurrentPeriodStart() != null
                && subscription.getCurrentPeriodEnd() != null) {
            subscription.setCurrentPeriodStart(
                    subscription.getCurrentPeriodStart().plus(paused));
            subscription.setCurrentPeriodEnd(
                    subscription.getCurrentPeriodEnd().plus(paused));
        }
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setPausedAt(null);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.RESUMED,
                "fromPause;pausedSeconds=" + paused.getSeconds()
                        + ";periodStartBeforePause=" + prePausePeriodStart);
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_RESUMED,
                subscription, "fromPause;pausedSeconds=" + paused.getSeconds()
                        + ";periodStartBeforePause=" + prePausePeriodStart);
        return toView(subscription);
    }

    /**
     * 续费订阅：以当前周期长度为新周期，状态恢复为 ACTIVE。
     */
    @Transactional
    public SubscriptionView renewSubscription(UUID subscriptionId,
                                             RenewSubscriptionRequest request) {
        SubscriptionEntity subscription = subscriptionRepository
                .findByIdForUpdate(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
        if (subscription.getStatus() != SubscriptionStatus.ACTIVE
                && subscription.getStatus() != SubscriptionStatus.PAST_DUE) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "当前订阅不能续费", Map.of("status", "只有 ACTIVE 或 PAST_DUE 订阅可以续费"));
        }
        requireActiveCustomer(subscription.getCustomerId(), "停用客户不能续费");
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String paymentReference = SubscriptionRules.requirePaymentReference(
                request.paymentReference());
        if (paymentReference.equals(subscription.getLastPaymentReference())) {
            return toView(subscription);
        }
        // 已用于本订阅历史续费的支付意图不能再次顺延周期；
        // 关联由支付服务串行化，其他订阅关联同一意图会收到 409
        if (subscription.getRenewedWithPaymentReferences() != null
                && subscription.getRenewedWithPaymentReferences()
                        .contains(paymentReference)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "支付已用于续费",
                    Map.of("paymentReference", "该支付意图已被本订阅使用"));
        }
        Instant now = Instant.now();
        Instant periodStart = subscription.getCurrentPeriodStart();
        Instant periodEnd = subscription.getCurrentPeriodEnd();
        if (periodStart == null || periodEnd == null || !periodEnd.isAfter(periodStart)) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "订阅周期异常", Map.of("period", "订阅周期不合法"));
        }
        // 周期按创建时落库的计费周期与起订日锚点重新推算，保持续费日稳定；
        // 不按首期时长顺延，也不反查目录服务
        Instant newStart = periodEnd.isAfter(now) ? periodEnd : now;
        Instant newEnd;
        if (periodEnd.isAfter(now)) {
            // 提前续费：从未结束的周期末顺延，锚点对齐起订日
            newEnd = SubscriptionRules.periodEnd(newStart,
                    subscription.getBillingAnchorDay(), subscription.getBillingInterval(),
                    subscription.getIntervalCount());
        } else {
            // 逾期续费：从续费当天开始一个完整周期，锚点只影响日号选择，
            // 不把过去锚点套到当天（否则周期可能只有一天或长达两个月）
            int anchorDay = SubscriptionRules.anchorDay(now);
            newEnd = SubscriptionRules.periodEnd(now, anchorDay,
                    subscription.getBillingInterval(), subscription.getIntervalCount());
            // 逾期续费从当天重新起算：锚点同步到当天，否则后续提前续费会沿用过期锚点
            subscription.setBillingAnchorDay(anchorDay);
        }

        claimPaymentReference(paymentReference, subscription.getTenantId(),
                subscription.getId(), now);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCanceledAt(null);
        subscription.setCurrentPeriodStart(newStart);
        subscription.setCurrentPeriodEnd(newEnd);
        subscription.setLastPaymentReference(paymentReference);
        subscription.addRenewedPaymentReference(paymentReference);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.RENEWED,
                "paymentReference=" + paymentReference);
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_RENEWED,
                subscription, "paymentReference=" + paymentReference);
        return toView(subscription);
    }

    /**
     * 占用支付引用：同一引用只能对应一个订阅，结账与续费共用全局唯一约束。
     */
    private void claimPaymentReference(String paymentReference, UUID tenantId,
                                       UUID subscriptionId, Instant now) {
        if (paymentReferenceRepository.existsById(paymentReference)) {
            throw usedPaymentReference();
        }
        SubscriptionPaymentReferenceEntity usage = new SubscriptionPaymentReferenceEntity();
        usage.setPaymentReference(paymentReference);
        usage.setTenantId(tenantId);
        usage.setSubscriptionId(subscriptionId);
        usage.setCreatedAt(now);
        try {
            paymentReferenceRepository.saveAndFlush(usage);
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            throw usedPaymentReference();
        }
    }

    private static BareZenException usedPaymentReference() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "支付引用已被使用", Map.of("paymentReference", "该支付意图已用于其他订阅或结账"));
    }

    /**
     * 列出已到周期结束时间的 ACTIVE 或 TRIALING 订阅，供定时任务处理。
     */
    @Transactional(readOnly = true)
    public List<UUID> findDueSubscriptionIds() {
        Instant now = Instant.now();
        List<UUID> ids = new java.util.ArrayList<>();
        ids.addAll(subscriptionRepository
                .findTop50ByStatusAndCurrentPeriodEndLessThanEqualOrderByCurrentPeriodEndAsc(
                        SubscriptionStatus.ACTIVE, now)
                .stream().map(SubscriptionEntity::getId).toList());
        ids.addAll(subscriptionRepository
                .findTop50ByStatusAndCurrentPeriodEndLessThanEqualOrderByCurrentPeriodEndAsc(
                        SubscriptionStatus.TRIALING, now)
                .stream().map(SubscriptionEntity::getId).toList());
        return ids;
    }

    /**
     * 处理单条到期订阅。
     *
     * <p>ACTIVE 已计划取消的转为 CANCELED，其余进入 PAST_DUE；
     * TRIALING 试用到期进入 PAST_DUE（试用无续费扣款，直接待处理）。</p>
     */
    @Transactional
    public SubscriptionView processDueSubscription(UUID subscriptionId) {
        SubscriptionEntity subscription = subscriptionRepository
                .findByIdForUpdate(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
        Instant now = Instant.now();
        boolean activeOrTrialing = subscription.getStatus() == SubscriptionStatus.ACTIVE
                || subscription.getStatus() == SubscriptionStatus.TRIALING;
        if (!activeOrTrialing || subscription.getCurrentPeriodEnd().isAfter(now)) {
            return toView(subscription);
        }

        if (SubscriptionRules.shouldCancelAtPeriodEnd(subscription.getStatus(),
                subscription.isCancelAtPeriodEnd())) {
            subscription.setStatus(SubscriptionStatus.CANCELED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setCanceledAt(now);
            subscription.setUpdatedAt(now);
            subscriptionRepository.save(subscription);
            appendEvent(subscription.getId(), SubscriptionEventType.CANCELED, "periodEnded");
            subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_CANCELED,
                    subscription, "periodEnded");
            return toView(subscription);
        }

        subscription.setStatus(SubscriptionStatus.PAST_DUE);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.PAST_DUE,
                "periodEnd=" + subscription.getCurrentPeriodEnd());
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_PAST_DUE,
                subscription, "periodEnd=" + subscription.getCurrentPeriodEnd());
        return toView(subscription);
    }

    /**
     * 将超过宽限期的 PAST_DUE 订阅标记为 EXPIRED。
     */
    @Transactional(readOnly = true)
    public List<UUID> findExpirableSubscriptionIds(Duration gracePeriod) {
        Instant cutoff = Instant.now().minus(gracePeriod);
        return subscriptionRepository
                .findTop50ByStatusAndUpdatedAtLessThanEqualOrderByUpdatedAtAsc(
                        SubscriptionStatus.PAST_DUE, cutoff)
                .stream().map(SubscriptionEntity::getId).toList();
    }

    /**
     * 过期单条订阅：PAST_DUE 超过宽限期后进入 EXPIRED。
     */
    @Transactional
    public SubscriptionView expireSubscription(UUID subscriptionId) {
        SubscriptionEntity subscription = subscriptionRepository
                .findByIdForUpdate(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
        if (subscription.getStatus() != SubscriptionStatus.PAST_DUE) {
            return toView(subscription);
        }
        Instant now = Instant.now();
        subscription.setStatus(SubscriptionStatus.EXPIRED);
        subscription.setUpdatedAt(now);
        subscriptionRepository.save(subscription);
        appendEvent(subscription.getId(), SubscriptionEventType.EXPIRED, "gracePeriodEnded");
        subscriptionEventPublisher.publish(SubscriptionEventPublisher.EVENT_EXPIRED,
                subscription, "gracePeriodEnded");
        return toView(subscription);
    }

    private SubscriptionView findSubscriptionOfCompletedSession(UUID checkoutSessionId) {
        return findSubscriptionByCheckoutSessionId(checkoutSessionId)
                .orElseThrow(() -> new BareZenException(CommonErrorCode.CONFLICT,
                        "结账会话已完成", Map.of("id", "已完成会话缺少订阅记录")));
    }

    private void appendEvent(UUID subscriptionId, SubscriptionEventType type, String detail) {
        SubscriptionEventEntity event = new SubscriptionEventEntity();
        event.setId(UUID.randomUUID());
        event.setSubscriptionId(subscriptionId);
        event.setType(type);
        event.setDetail(detail);
        event.setCreatedAt(Instant.now());
        subscriptionEventRepository.save(event);
    }

    private CustomerEntity requireCustomer(UUID customerId) {
        return customerRepository.findById(requireId(customerId, "customerId"))
                .orElseThrow(SubscriptionService::customerNotFound);
    }

    private CheckoutSessionEntity requireCheckoutSession(UUID checkoutSessionId) {
        return checkoutSessionRepository.findById(requireId(checkoutSessionId, "checkoutSessionId"))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "结账会话不存在", Map.of("id", "结账会话不存在")));
    }

    private CheckoutSessionEntity requireCheckoutSessionForUpdate(UUID checkoutSessionId) {
        return checkoutSessionRepository
                .findByIdForUpdate(requireId(checkoutSessionId, "checkoutSessionId"))
                .orElseThrow(() -> new BareZenException(CommonErrorCode.NOT_FOUND,
                        "结账会话不存在", Map.of("id", "结账会话不存在")));
    }

    private SubscriptionEntity requireSubscription(UUID subscriptionId) {
        return subscriptionRepository.findById(requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
    }

    private SubscriptionEntity requireSubscriptionForUpdate(UUID subscriptionId) {
        return subscriptionRepository.findByIdForUpdate(
                        requireId(subscriptionId, "subscriptionId"))
                .orElseThrow(SubscriptionService::subscriptionNotFound);
    }

    private static BareZenException subscriptionNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "订阅不存在", Map.of("id", "订阅不存在"));
    }

    private static UUID requireId(UUID id, String field) {
        if (id == null) {
            throw invalid(field, field + " 不能为空");
        }
        return id;
    }

    private static String checkoutSessionDetail(UUID checkoutSessionId) {
        return "checkoutSessionId=" + checkoutSessionId;
    }

    private static CustomerView toView(CustomerEntity customer) {
        return new CustomerView(customer.getId(), customer.getTenantId(), customer.getEmail(),
                customer.getName(), customer.getExternalRef(), customer.getStatus().name(),
                customer.getCreatedAt(), customer.getUpdatedAt());
    }

    private static CheckoutSessionView toView(CheckoutSessionEntity session) {
        return new CheckoutSessionView(session.getId(), session.getTenantId(),
                session.getCustomerId(), session.getPlanId(), session.getPriceId(),
                session.getStatus().name(), session.getSuccessUrl(), session.getCancelUrl(),
                session.getExpiresAt(), session.getCreatedAt(), session.getCompletedAt(),
                session.getPaymentReference());
    }

    private static SubscriptionView toView(SubscriptionEntity subscription) {
        return new SubscriptionView(subscription.getId(), subscription.getTenantId(),
                subscription.getCustomerId(), subscription.getPlanId(), subscription.getPriceId(),
                subscription.getStatus().name(), subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(), subscription.isCancelAtPeriodEnd(),
                subscription.getCreatedAt(), subscription.getUpdatedAt(),
                subscription.getCanceledAt(), subscription.getPausedAt());
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }

    private static BareZenException customerNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "客户不存在", Map.of("customerId", "该租户下客户不存在"));
    }

    private static BareZenException customerConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "客户邮箱已被使用", Map.of("email", "该租户下邮箱已被使用"));
    }

    private static BareZenException cancelConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "当前订阅不能取消", Map.of("status", "只有 ACTIVE 订阅可以取消"));
    }

    private static BareZenException resumeConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "当前订阅不能恢复",
                Map.of("cancelAtPeriodEnd", "只有已计划周期结束时取消的 ACTIVE 订阅可以恢复"));
    }
}
