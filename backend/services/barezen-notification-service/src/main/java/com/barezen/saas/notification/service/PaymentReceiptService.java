package com.barezen.saas.notification.service;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.notification.client.CustomerClient;
import com.barezen.saas.notification.client.CustomerContact;
import com.barezen.saas.notification.web.CreateMessageRequest;
import com.barezen.saas.notification.web.MessageView;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * 支付成功回执通知。
 *
 * <p>从订阅服务读取客户邮箱，使用 payment-receipt 模板登记并发送消息。
 * 模板未配置或客户不存在时记录日志后跳过，不阻塞事件消费。</p>
 */
@Service
public class PaymentReceiptService {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_INTENT_SUCCEEDED;
    public static final String TEMPLATE_CODE = "payment-receipt";

    private static final Logger log = LoggerFactory.getLogger(PaymentReceiptService.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final NotificationService notificationService;
    private final CustomerClient customerClient;

    public PaymentReceiptService(NotificationService notificationService,
                                 CustomerClient customerClient) {
        this.notificationService = notificationService;
        this.customerClient = customerClient;
    }

    /**
     * 处理支付成功事件，返回是否生成并发送了消息。
     */
    public boolean handle(EventEnvelope envelope) {
        if (!EVENT_TYPE.equals(envelope.eventType())) {
            return false;
        }
        UUID tenantId = parseId(envelope.tenantId());
        Object rawCustomerId = envelope.data().get("customerId");
        UUID customerId = parseId(rawCustomerId == null ? null : rawCustomerId.toString());
        if (tenantId == null || customerId == null) {
            log.warn("支付事件缺少租户或客户标识，跳过通知: eventId={}", envelope.eventId());
            return false;
        }
        if (!notificationService.hasTemplate(TEMPLATE_CODE)) {
            log.warn("通知模板未配置，跳过回执: template={}", TEMPLATE_CODE);
            return false;
        }

        Optional<MessageView> existing = notificationService
                .findMessageByEvent(tenantId, envelope.eventId().toString());
        if (existing.isPresent()) {
            // 已发送或发送中按幂等跳过；之前发送失败的消息重投时补发一次
            if (!NotificationRules.MESSAGE_FAILED.equals(existing.get().status())) {
                log.info("事件已处理，跳过去重通知: eventId={}", envelope.eventId());
                return false;
            }
            try {
                notificationService.sendMessage(existing.get().id());
                return true;
            } catch (RuntimeException exception) {
                log.warn("补发失败通知未成功: messageId={}", existing.get().id());
                return false;
            }
        }

        Optional<CustomerContact> contact = customerClient.findCustomer(customerId)
                .filter(candidate -> tenantId.equals(candidate.tenantId()))
                .filter(candidate -> "ACTIVE".equals(candidate.status()));
        if (contact.isEmpty()) {
            log.warn("客户不存在或不属于该租户，跳过回执: customerId={}", customerId);
            return false;
        }

        String payload = buildPayload(envelope);
        try {
            MessageView message = notificationService.createMessage(new CreateMessageRequest(
                    tenantId, contact.get().email(), TEMPLATE_CODE, payload,
                    envelope.eventId().toString()));
            notificationService.sendMessage(message.id());
            return true;
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            // 并发重复事件由唯一索引兜底，按已处理返回
            log.info("事件消息已由其他消费者创建: eventId={}", envelope.eventId());
            return false;
        }
    }

    private static String buildPayload(EventEnvelope envelope) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("paymentIntentId", envelope.data().get("paymentIntentId"));
        values.put("amount", envelope.data().get("amount"));
        values.put("currency", envelope.data().get("currency"));
        values.put("amountFormatted", NotificationRules.formatMinorAmount(
                envelope.data().get("amount"), envelope.data().get("currency")));
        values.put("occurredAt", envelope.occurredAt().toString());
        return MAPPER.writeValueAsString(values);
    }

    private static UUID parseId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}