package com.barezen.saas.notification.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.notification.delivery.DeliveryResult;
import com.barezen.saas.notification.delivery.NotificationProvider;
import com.barezen.saas.notification.delivery.NotificationRequest;
import com.barezen.saas.notification.message.NotificationMessageEntity;
import com.barezen.saas.notification.message.NotificationMessageRepository;
import com.barezen.saas.notification.template.NotificationTemplateEntity;
import com.barezen.saas.notification.template.NotificationTemplateRepository;
import com.barezen.saas.notification.web.CreateMessageRequest;
import com.barezen.saas.notification.web.CreateTemplateRequest;
import com.barezen.saas.notification.web.MessageView;
import com.barezen.saas.notification.web.TemplateView;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知业务：模板管理、消息登记与发送。
 *
 * <p>外部发送刻意不放在事务内：发送期间不持有数据库连接与行锁，
 * 结果由仓储的短事务保存。</p>
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";

    private final NotificationTemplateRepository templateRepository;
    private static final int MAX_SEND_ATTEMPTS = 5;

    private final NotificationMessageRepository messageRepository;
    private final NotificationProvider provider;

    public NotificationService(NotificationTemplateRepository templateRepository,
                               NotificationMessageRepository messageRepository,
                               NotificationProvider provider) {
        this.templateRepository = templateRepository;
        this.messageRepository = messageRepository;
        this.provider = provider;
    }

    /**
     * 创建模板，编码重复返回冲突。
     */
    @Transactional
    public TemplateView createTemplate(CreateTemplateRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String code = NotificationRules.requireCode(request.code());
        String channel = NotificationRules.requireChannel(request.channel());
        String subject = NotificationRules.requireSubject(request.subject());
        String body = NotificationRules.requireBody(request.body());
        if (templateRepository.existsByCode(code)) {
            throw templateConflict();
        }

        NotificationTemplateEntity template = new NotificationTemplateEntity();
        template.setId(UUID.randomUUID());
        template.setCode(code);
        template.setChannel(channel);
        template.setSubject(subject);
        template.setBody(body);
        template.setCreatedAt(Instant.now());
        try {
            templateRepository.saveAndFlush(template);
        } catch (DataIntegrityViolationException exception) {
            throw templateConflict();
        }
        return toView(template);
    }

    /**
     * 失败消息安排重试：指数退避（1..30 分钟），超过上限不再重试。
     */
    private void scheduleRetry(UUID messageId, int attempts, Instant now) {
        if (attempts >= MAX_SEND_ATTEMPTS) {
            return;
        }
        long backoff = Math.min(1800L, 60L << Math.min(attempts, 5));
        messageRepository.scheduleRetry(messageId, NotificationRules.MESSAGE_FAILED,
                now.plusSeconds(backoff));
    }

    /**
     * 重试到期的失败消息。
     */
    @Transactional
    public int retryFailed() {
        int retried = 0;
        for (NotificationMessageEntity message : messageRepository
                .findTop20ByStatusAndAttemptsLessThanAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                        NotificationRules.MESSAGE_FAILED, MAX_SEND_ATTEMPTS, Instant.now())) {
            try {
                sendMessage(message.getId());
                retried++;
            } catch (RuntimeException exception) {
                log.warn("通知重试失败，等待下一轮: messageId={}", message.getId());
            }
        }
        return retried;
    }

    /**
     * 回收长时间停留在 SENDING 的消息，交给人工或后续重试。
     */
    @Transactional
    public int recoverStaleSending() {
        return messageRepository.recoverStaleSending(Instant.now().minusSeconds(600));
    }

    /**
     * 按租户与事件 ID 查询消息，供事件消费幂等判断。
     */
    @Transactional(readOnly = true)
    public Optional<MessageView> findMessageByEvent(UUID tenantId, String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return Optional.empty();
        }
        return messageRepository.findByTenantIdAndEventId(
                        NotificationRules.requireId(tenantId, "tenantId", "租户 ID"),
                        eventId.trim())
                .map(NotificationService::toView);
    }

    /**
     * 按编码升序分页列出模板。
     */
    @Transactional(readOnly = true)
    public Page<TemplateView> listTemplates(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return templateRepository.findAllByOrderByCodeAsc(
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(NotificationService::toView);
    }

    /**
     * 判断模板是否存在，供事件消费跳过未配置的通知。
     */
    @Transactional(readOnly = true)
    public boolean hasTemplate(String code) {
        return templateRepository.findByCode(NotificationRules.requireCode(code)).isPresent();
    }

    /**
     * 按编码查询模板。
     */
    @Transactional(readOnly = true)
    public TemplateView findTemplate(String code) {
        String requiredCode = NotificationRules.requireCode(code);
        return toView(requireTemplate(requiredCode));
    }

    /**
     * 登记消息，状态为 PENDING，发送由显式接口触发。
     */
    @Transactional
    public MessageView createMessage(CreateMessageRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID tenantId = NotificationRules.requireId(request.tenantId(), "tenantId", "租户 ID");
        String recipient = NotificationRules.requireRecipient(request.recipient());
        String templateCode = NotificationRules.requireCode(request.templateCode());
        String payload = NotificationRules.optionalPayload(request.payload());
        requireTemplate(templateCode);

        String eventId = request.eventId() == null || request.eventId().isBlank()
                ? null : request.eventId().trim();
        if (eventId != null && eventId.length() > 100) {
            throw invalid("eventId", "事件 ID 长度不能超过100");
        }
        if (eventId != null
                && messageRepository.findByTenantIdAndEventId(tenantId, eventId).isPresent()) {
            throw new BareZenException(CommonErrorCode.CONFLICT,
                    "事件已处理", Map.of("eventId", "该事件已生成消息"));
        }

        NotificationMessageEntity message = new NotificationMessageEntity();
        message.setId(UUID.randomUUID());
        message.setTenantId(tenantId);
        message.setEventId(eventId);
        message.setRecipient(recipient);
        message.setTemplateCode(templateCode);
        message.setPayload(payload);
        message.setStatus(NotificationRules.MESSAGE_PENDING);
        message.setLastError(null);
        message.setCreatedAt(Instant.now());
        message.setSentAt(null);
        messageRepository.saveAndFlush(message);
        return toView(message);
    }

    /**
     * 查询单条消息。
     */
    @Transactional(readOnly = true)
    public MessageView findMessage(UUID messageId) {
        UUID requiredId = NotificationRules.requireId(messageId, "messageId", "消息 ID");
        return toView(requireMessage(requiredId));
    }

    /**
     * 按租户列出消息，按创建时间倒序，最多 200 条。
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<MessageView> listMessages(
            UUID tenantId, int page, int size) {
        UUID requiredTenantId = NotificationRules.requireId(tenantId, "tenantId", "租户 ID");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        int safePage = Math.max(page, 0);
        return messageRepository.findByTenantIdOrderByCreatedAtDesc(requiredTenantId,
                        org.springframework.data.domain.PageRequest.of(safePage, safeSize))
                .map(NotificationService::toView);
    }

    /**
     * 发送消息。外部调用在事务之外，成功写 SENT 与 sent_at，失败写 FAILED 与安全文案。
     */
    public MessageView sendMessage(UUID messageId) {
        UUID requiredId = NotificationRules.requireId(messageId, "messageId", "消息 ID");
        NotificationMessageEntity message = requireMessage(requiredId);
        if (!NotificationRules.canSend(message.getStatus())) {
            throw messageConflict(message.getStatus());
        }
        NotificationTemplateEntity template = requireTemplate(message.getTemplateCode());

        // 先原子抢占发送权，并发请求只有一个能进入发送
        if (messageRepository.claimForSending(requiredId, Instant.now()) == 0) {
            throw messageConflict(requireMessage(requiredId).getStatus());
        }

        NotificationRequest request;
        try {
            request = new NotificationRequest(template.getCode(), message.getRecipient(),
                    NotificationRules.render(template.getSubject(), message.getPayload()),
                    NotificationRules.render(template.getBody(), message.getPayload()));
        } catch (RuntimeException exception) {
            messageRepository.finishSending(requiredId, NotificationRules.MESSAGE_FAILED,
                    null, "通知模板渲染失败");
            return toView(requireMessage(requiredId));
        }
        Instant now = Instant.now();
        try {
            DeliveryResult result = provider.send(request);
            if (result.success()) {
                finishSending(requiredId, NotificationRules.MESSAGE_SENT, now, null);
            } else {
                finishSending(requiredId, NotificationRules.MESSAGE_FAILED, null,
                        NotificationRules.truncateError(result.errorMessage()));
                scheduleRetry(requiredId, message.getAttempts(), now);
            }
        } catch (RuntimeException exception) {
            finishSending(requiredId, NotificationRules.MESSAGE_FAILED, null,
                    "发送渠道暂时不可用");
            scheduleRetry(requiredId, message.getAttempts(), now);
        }
        return toView(requireMessage(requiredId));
    }

    private void finishSending(UUID messageId, String status, Instant sentAt, String error) {
        int updated = messageRepository.finishSending(messageId, status, sentAt, error);
        if (updated == 0) {
            log.warn("通知发送结果未写入，消息可能已被回收: messageId={}", messageId);
        }
    }

    private NotificationTemplateEntity requireTemplate(String code) {
        return templateRepository.findByCode(code)
                .orElseThrow(NotificationService::templateNotFound);
    }

    private NotificationMessageEntity requireMessage(UUID messageId) {
        return messageRepository.findById(messageId)
                .orElseThrow(NotificationService::messageNotFound);
    }

    private static TemplateView toView(NotificationTemplateEntity template) {
        return new TemplateView(template.getId(), template.getCode(), template.getChannel(),
                template.getSubject(), template.getBody(), template.getCreatedAt());
    }

    private static MessageView toView(NotificationMessageEntity message) {
        return new MessageView(message.getId(), message.getTenantId(), message.getRecipient(),
                message.getTemplateCode(), message.getPayload(), message.getStatus(),
                message.getLastError(), message.getCreatedAt(), message.getSentAt());
    }

    private static BareZenException templateConflict() {
        return new BareZenException(CommonErrorCode.CONFLICT,
                "模板编码已存在", Map.of("code", "模板编码已存在"));
    }

    private static BareZenException templateNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "模板不存在", Map.of("templateCode", "模板不存在"));
    }

    private static BareZenException messageNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "消息不存在", Map.of("messageId", "消息不存在"));
    }

    private static BareZenException messageConflict(String status) {
        String hint = NotificationRules.MESSAGE_SENT.equals(status)
                ? "消息已发送，不能重复发送"
                : "仅 PENDING 或 FAILED 状态可发送";
        return new BareZenException(CommonErrorCode.CONFLICT,
                "消息状态不允许发送", Map.of("status", hint));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}