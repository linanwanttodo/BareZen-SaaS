package com.barezen.saas.webhook.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.webhook.delivery.DeliveryResult;
import com.barezen.saas.webhook.delivery.EndpointTarget;
import com.barezen.saas.webhook.delivery.WebhookDeliveryAttemptEntity;
import com.barezen.saas.webhook.delivery.WebhookDeliveryAttemptRepository;
import com.barezen.saas.webhook.delivery.WebhookDeliveryEntity;
import com.barezen.saas.webhook.delivery.WebhookDeliveryRepository;
import com.barezen.saas.webhook.delivery.WebhookSender;
import com.barezen.saas.webhook.endpoint.WebhookEndpointEntity;
import com.barezen.saas.webhook.endpoint.WebhookEndpointRepository;
import com.barezen.saas.webhook.web.CreateDeliveryRequest;
import com.barezen.saas.webhook.web.CreateEndpointRequest;
import com.barezen.saas.webhook.web.DeliveryView;
import com.barezen.saas.webhook.web.DeliveryAttemptView;
import com.barezen.saas.webhook.web.EndpointView;
import com.barezen.saas.webhook.web.RotateSecretRequest;
import com.barezen.saas.webhook.web.RotatedSecretView;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Webhook 业务：端点注册、停用、投递登记与重试。
 *
 * <p>网络投递刻意不放在长事务内：读取与保存由仓储的短事务完成，
 * HTTP 调用期间不持有数据库连接与行锁。</p>
 */
@Service
public class WebhookService {

    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);
    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final WebhookEndpointRepository endpointRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookDeliveryAttemptRepository attemptRepository;
    private final WebhookSender sender;
    private final WebhookSecretCipher secretCipher;

    public WebhookService(WebhookEndpointRepository endpointRepository,
                          WebhookDeliveryRepository deliveryRepository,
                          WebhookDeliveryAttemptRepository attemptRepository,
                          WebhookSender sender,
                          WebhookSecretCipher secretCipher) {
        this.endpointRepository = endpointRepository;
        this.deliveryRepository = deliveryRepository;
        this.attemptRepository = attemptRepository;
        this.sender = sender;
        this.secretCipher = secretCipher;
    }

    /**
     * 注册端点，返回的 secret 为掩码。
     */
    @Transactional
    public EndpointView createEndpoint(CreateEndpointRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID tenantId = WebhookRules.requireId(request.tenantId(), "tenantId", "租户 ID");
        String url = WebhookRules.requireUrl(request.url());
        String secret = WebhookRules.requireSecret(request.secret());
        String events = WebhookRules.requireEvents(request.events());

        Instant now = Instant.now();
        WebhookEndpointEntity endpoint = new WebhookEndpointEntity();
        endpoint.setId(UUID.randomUUID());
        endpoint.setTenantId(tenantId);
        endpoint.setUrl(url);
        endpoint.setSecret(secretCipher.encrypt(secret));
        endpoint.setEvents(events);
        endpoint.setStatus(WebhookRules.ENDPOINT_ACTIVE);
        endpoint.setCreatedAt(now);
        endpoint.setUpdatedAt(now);
        endpointRepository.saveAndFlush(endpoint);
        return toView(endpoint);
    }

    /**
     * 按 ID 查询端点，返回脱敏视图。
     */
    @Transactional(readOnly = true)
    public EndpointView findEndpoint(UUID endpointId) {
        UUID requiredId = WebhookRules.requireId(endpointId, "endpointId", "端点 ID");
        return toView(requireEndpoint(requiredId));
    }

    /**
     * 按租户列出端点，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public List<EndpointView> listEndpoints(UUID tenantId) {
        UUID requiredTenantId = WebhookRules.requireId(tenantId, "tenantId", "租户 ID");
        return endpointRepository.findByTenantIdOrderByCreatedAtDesc(requiredTenantId).stream()
                .map(this::toView)
                .toList();
    }

    /**
     * 轮换端点签名密钥。请求未提供时生成随机密钥，原文只在本次响应返回。
     */
    @Transactional
    public RotatedSecretView rotateSecret(UUID endpointId, RotateSecretRequest request) {
        UUID requiredId = WebhookRules.requireId(endpointId, "endpointId", "端点 ID");
        WebhookEndpointEntity endpoint = requireEndpoint(requiredId);
        String secret = request == null || request.secret() == null || request.secret().isBlank()
                ? generateSecret()
                : WebhookRules.requireSecret(request.secret());
        endpoint.setSecret(secretCipher.encrypt(secret));
        endpoint.setUpdatedAt(Instant.now());
        try {
            endpointRepository.saveAndFlush(endpoint);
        } catch (org.springframework.dao.OptimisticLockingFailureException exception) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "端点已被其他操作更新",
                    Map.of("endpointId", "并发轮换冲突，请重试"));
        }
        return new RotatedSecretView(endpoint.getId(), secret);
    }

    /**
     * 停用端点，重复停用保持幂等。
     */
    @Transactional
    public EndpointView disableEndpoint(UUID endpointId) {
        UUID requiredId = WebhookRules.requireId(endpointId, "endpointId", "端点 ID");
        WebhookEndpointEntity endpoint = requireEndpoint(requiredId);
        endpoint.setStatus(WebhookRules.ENDPOINT_DISABLED);
        endpoint.setUpdatedAt(Instant.now());
        endpointRepository.saveAndFlush(endpoint);
        return toView(endpoint);
    }

    /**
     * 登记投递。同一端点与事件 ID 重复时返回已有记录，不重复投递。
     */
    @Transactional
    public DeliveryRegistration registerDelivery(CreateDeliveryRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID endpointId = WebhookRules.requireId(request.endpointId(), "endpointId", "端点 ID");
        String eventId = WebhookRules.requireEventId(request.eventId());
        String eventType = WebhookRules.requireEventType(request.eventType());
        String payload = WebhookRules.requirePayload(request.payload());

        WebhookEndpointEntity endpoint = requireEndpoint(endpointId);
        if (!WebhookRules.ENDPOINT_ACTIVE.equals(endpoint.getStatus())) {
            throw endpointDisabled();
        }
        if (!WebhookRules.supportsEvent(endpoint.getEvents(), eventType)) {
            throw invalid("eventType", "该端点未订阅此事件");
        }
        return deliveryRepository.findByEndpointIdAndEventId(endpointId, eventId)
                .map(existing -> new DeliveryRegistration(toView(existing), false))
                .orElseGet(() -> createNewDelivery(endpointId, eventId, eventType, payload));
    }

    private DeliveryRegistration createNewDelivery(UUID endpointId, String eventId,
                                                   String eventType, String payload) {
        Instant now = Instant.now();
        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity();
        delivery.setId(UUID.randomUUID());
        delivery.setEndpointId(endpointId);
        delivery.setEventId(eventId);
        delivery.setEventType(eventType);
        delivery.setPayload(payload);
        delivery.setStatus(WebhookRules.DELIVERY_PENDING);
        delivery.setAttempts(0);
        delivery.setNextAttemptAt(null);
        delivery.setLastError(null);
        delivery.setCreatedAt(now);
        delivery.setUpdatedAt(now);
        try {
            deliveryRepository.saveAndFlush(delivery);
        } catch (DataIntegrityViolationException exception) {
            throw deliveryConflict();
        }
        return new DeliveryRegistration(toView(delivery), true);
    }

    /**
     * 把领域事件投递给租户下订阅了该事件的活跃端点。
     *
     * <p>同一端点与事件 ID 只登记一次，重复消费不会重复投递。</p>
     */
    public int deliverEvent(EventEnvelope envelope) {
        if (envelope.tenantId() == null || envelope.tenantId().isBlank()) {
            return 0;
        }
        UUID tenantId;
        try {
            tenantId = UUID.fromString(envelope.tenantId());
        } catch (IllegalArgumentException exception) {
            log.warn("事件租户 ID 不合法，跳过投递: eventId={}", envelope.eventId());
            return 0;
        }

        String payload = new String(EnvelopeCodec.encode(envelope), StandardCharsets.UTF_8);
        int delivered = 0;
        for (WebhookEndpointEntity endpoint : endpointRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            if (!WebhookRules.ENDPOINT_ACTIVE.equals(endpoint.getStatus())
                    || !WebhookRules.supportsEvent(endpoint.getEvents(), envelope.eventType())) {
                continue;
            }
            try {
                DeliveryRegistration registration = registerDelivery(new CreateDeliveryRequest(
                        endpoint.getId(), envelope.eventId().toString(), envelope.eventType(),
                        payload));
                String status = registration.delivery().status();
                boolean retryable = WebhookRules.DELIVERY_PENDING.equals(status)
                        || WebhookRules.DELIVERY_RETRYING.equals(status);
                if (registration.created() || retryable) {
                    attemptDelivery(registration.delivery().id());
                    delivered++;
                }
            } catch (BareZenException exception) {
                if (exception.errorCode() == CommonErrorCode.CONFLICT) {
                    // 并发消费可能已登记记录，补投未完成的记录
                    deliveryRepository.findByEndpointIdAndEventId(endpoint.getId(),
                                    envelope.eventId().toString())
                            .filter(existing -> WebhookRules.DELIVERY_PENDING.equals(
                                            existing.getStatus())
                                    || WebhookRules.DELIVERY_RETRYING.equals(
                                            existing.getStatus()))
                            .ifPresent(existing -> {
                                try {
                                    attemptDelivery(existing.getId());
                                } catch (BareZenException nested) {
                                    if (nested.errorCode() != CommonErrorCode.CONFLICT) {
                                        throw nested;
                                    }
                                    log.warn("并发补投冲突，跳过: deliveryId={}",
                                            existing.getId());
                                }
                            });
                    continue;
                }
                throw exception;
            }
        }
        return delivered;
    }

    /**
     * 立即投递一次。网络调用在事务之外，结果用短事务保存。
     */
    public DeliveryView attemptDelivery(UUID deliveryId) {
        WebhookDeliveryEntity delivery = requireDelivery(deliveryId);
        WebhookEndpointEntity endpoint = requireEndpoint(delivery.getEndpointId());
        if (!WebhookRules.ENDPOINT_ACTIVE.equals(endpoint.getStatus())) {
            throw endpointDisabled();
        }
        // 原子抢占，避免并发重复投递
        if (deliveryRepository.claimForAttempt(deliveryId, Instant.now(),
                WebhookRules.MAX_ATTEMPTS) == 0) {
            throw deliveryConflict(requireDelivery(deliveryId).getStatus());
        }

        EndpointTarget target = new EndpointTarget(endpoint.getUrl(),
                secretCipher.decrypt(endpoint.getSecret()),
                delivery.getEventId(), delivery.getEventType(), delivery.getPayload());
        DeliveryResult result = sender.send(target);

        Instant now = Instant.now();
        int attempts = delivery.getAttempts() + 1;
        WebhookDeliveryAttemptEntity attempt = new WebhookDeliveryAttemptEntity();
        attempt.setId(UUID.randomUUID());
        attempt.setDeliveryId(deliveryId);
        attempt.setAttempt(attempts);
        attempt.setSuccess(result.success());
        attempt.setResponseStatus(result.responseStatus());
        attempt.setError(result.success() ? null
                : WebhookRules.truncateError(result.errorMessage()));
        attempt.setCreatedAt(now);
        attemptRepository.save(attempt);
        delivery.setAttempts(attempts);
        delivery.setUpdatedAt(now);
        if (result.success()) {
            delivery.setStatus(WebhookRules.DELIVERY_DELIVERED);
            delivery.setNextAttemptAt(null);
            delivery.setLastError(null);
        } else {
            delivery.setLastError(WebhookRules.truncateError(result.errorMessage()));
            if (attempts >= WebhookRules.MAX_ATTEMPTS) {
                delivery.setStatus(WebhookRules.DELIVERY_EXHAUSTED);
                delivery.setNextAttemptAt(null);
            } else {
                long backoff = WebhookRules.backoffMillis(attempts);
                delivery.setStatus(WebhookRules.DELIVERY_RETRYING);
                delivery.setNextAttemptAt(now.plusMillis(backoff));
            }
        }
        deliveryRepository.saveAndFlush(delivery);
        return toView(delivery);
    }

    /**
     * 按投递列出逐次尝试记录。
     */
    @Transactional(readOnly = true)
    public List<DeliveryAttemptView> listAttempts(UUID deliveryId) {
        requireDelivery(WebhookRules.requireId(deliveryId, "deliveryId", "投递 ID"));
        return attemptRepository.findByDeliveryIdOrderByAttemptAsc(deliveryId).stream()
                .map(WebhookService::toView)
                .toList();
    }

    /**
     * 手动重试。次数耗尽后返回冲突，不发起网络请求。
     */
    public DeliveryView retryDelivery(UUID deliveryId) {
        WebhookDeliveryEntity delivery = requireDelivery(deliveryId);
        if (WebhookRules.DELIVERY_DELIVERED.equals(delivery.getStatus())) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "投递已完成", Map.of("status", "已投递的记录不能重试"));
        }
        if (WebhookRules.DELIVERY_EXHAUSTED.equals(delivery.getStatus())) {
            // 条件更新只允许从 EXHAUSTED 复位，并发重试不会覆盖已投递结果
            deliveryRepository.resetExhausted(deliveryId, Instant.now());
        }
        return attemptDelivery(deliveryId);
    }

    /**
     * 扫描到达重试时间的投递并逐条尝试，供定时任务调用。
     */
    /**
     * 回收超时的发送中记录，防止进程崩溃后永久卡住。
     */
    public int recoverStaleDeliveries() {
        Instant now = Instant.now();
        Instant threshold = now.minusSeconds(300);
        return deliveryRepository.recoverStaleSending(now, threshold)
                + deliveryRepository.recoverStalePending(now, threshold);
    }

    public int retryDueDeliveries() {
        List<WebhookDeliveryEntity> due = deliveryRepository
                .findTop20ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
                        WebhookRules.DELIVERY_RETRYING, Instant.now());
        int attempted = 0;
        for (WebhookDeliveryEntity delivery : due) {
            try {
                attemptDelivery(delivery.getId());
                attempted++;
            } catch (BareZenException exception) {
                if (exception.getMessage() != null
                        && exception.getMessage().contains("端点已停用")) {
                    // 停用端点的投递永远无法投出：直接置为 EXHAUSTED，
                    // 否则它占据每轮扫描的前 20 位，其他投递被饿死
                    deliveryRepository.markExhausted(delivery.getId(), Instant.now(),
                            "端点已停用，停止重试");
                    continue;
                }
                // 单条失败不影响其余投递，下一轮扫描会再次尝试
            }
        }
        return attempted;
    }

    /**
     * 自动重放超过截止时间仍处于 EXHAUSTED 的投递（仅活跃端点）。
     *
     * <p>每次最多处理 limit 条，按最近更新时间升序，避免一次占用过多时间。</p>
     */
    public int replayExhaustedDeliveries(Instant cutoff, int limit) {
        if (cutoff == null) {
            throw invalid("cutoff", "截止时间不能为空");
        }
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        List<WebhookDeliveryEntity> candidates = deliveryRepository
                .findReplayableExhausted(cutoff, org.springframework.data.domain.PageRequest.of(0, safeLimit));
        Instant now = Instant.now();
        int replayed = 0;
        for (WebhookDeliveryEntity delivery : candidates) {
            if (deliveryRepository.scheduleReplay(delivery.getId(), now) == 1) {
                replayed++;
            }
        }
        return replayed;
    }

    /**
     * 按端点列出投递记录，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<DeliveryView> listDeliveries(
            UUID endpointId, int page, int size) {
        UUID requiredId = WebhookRules.requireId(endpointId, "endpointId", "端点 ID");
        requireEndpoint(requiredId);
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        int safePage = Math.max(page, 0);
        return deliveryRepository.findByEndpointIdOrderByCreatedAtDesc(requiredId,
                        org.springframework.data.domain.PageRequest.of(safePage, safeSize))
                .map(WebhookService::toView);
    }

    /**
     * 查询单条投递记录。
     */
    @Transactional(readOnly = true)
    public DeliveryView findDelivery(UUID deliveryId) {
        UUID requiredId = WebhookRules.requireId(deliveryId, "deliveryId", "投递记录 ID");
        return toView(requireDelivery(requiredId));
    }

    private WebhookEndpointEntity requireEndpoint(UUID endpointId) {
        return endpointRepository.findById(endpointId)
                .orElseThrow(WebhookService::endpointNotFound);
    }

    private WebhookDeliveryEntity requireDelivery(UUID deliveryId) {
        return deliveryRepository.findById(deliveryId)
                .orElseThrow(WebhookService::deliveryNotFound);
    }

    private static String generateSecret() {
        byte[] bytes = new byte[32];
        SecureRandomHolder.RANDOM.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static DeliveryAttemptView toView(WebhookDeliveryAttemptEntity attempt) {
        return new DeliveryAttemptView(attempt.getId(), attempt.getDeliveryId(),
                attempt.getAttempt(), attempt.isSuccess(), attempt.getResponseStatus(),
                attempt.getError(), attempt.getCreatedAt());
    }

    private EndpointView toView(WebhookEndpointEntity endpoint) {
        return new EndpointView(endpoint.getId(), endpoint.getTenantId(), endpoint.getUrl(),
                WebhookRules.maskSecret(secretCipher.decrypt(endpoint.getSecret())),
                WebhookRules.splitEvents(endpoint.getEvents()), endpoint.getStatus(),
                endpoint.getCreatedAt(), endpoint.getUpdatedAt());
    }

    private static DeliveryView toView(WebhookDeliveryEntity delivery) {
        return new DeliveryView(delivery.getId(), delivery.getEndpointId(),
                delivery.getEventId(), delivery.getEventType(), delivery.getPayload(),
                delivery.getStatus(), delivery.getAttempts(), delivery.getNextAttemptAt(),
                delivery.getLastError(), delivery.getCreatedAt(), delivery.getUpdatedAt());
    }

    private static BareZenException endpointNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "端点不存在", Map.of("endpointId", "端点不存在"));
    }

    private static BareZenException deliveryNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "投递记录不存在", Map.of("deliveryId", "投递记录不存在"));
    }

    private static BareZenException endpointDisabled() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "端点已停用", Map.of("endpointId", "端点已停用"));
    }

    private static BareZenException deliveryConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "事件已投递", Map.of("eventId", "同一端点下事件已存在"));
    }

    private static BareZenException deliveryConflict(String status) {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "投递状态不允许执行", Map.of("status", "当前状态为 " + status));
    }

    private static BareZenException retryExhausted() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "重试次数已耗尽", Map.of("deliveryId", "重试次数已耗尽"));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}