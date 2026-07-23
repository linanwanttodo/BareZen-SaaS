package com.barezen.saas.notification.service;

import com.barezen.saas.contracts.event.EventEnvelope;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.notification.client.CustomerClient;
import com.barezen.saas.notification.client.CustomerContact;
import com.barezen.saas.notification.service.NotificationRules;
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
 * 退款失败通知。
 */
@Service
public class RefundFailureNotificationService {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_REFUND_FAILED;
    public static final String TEMPLATE_CODE = "refund-failed";

    private static final Logger log = LoggerFactory.getLogger(
            RefundFailureNotificationService.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final NotificationService notificationService;
    private final CustomerClient customerClient;

    public RefundFailureNotificationService(NotificationService notificationService,
                                            CustomerClient customerClient) {
        this.notificationService = notificationService;
        this.customerClient = customerClient;
    }

    public boolean handle(EventEnvelope envelope) {
        if (!EVENT_TYPE.equals(envelope.eventType())) {
            return false;
        }
        UUID tenantId = parseId(envelope.tenantId());
        Object rawCustomerId = envelope.data().get("customerId");
        UUID customerId = parseId(rawCustomerId == null ? null : rawCustomerId.toString());
        if (tenantId == null || customerId == null) {
            return false;
        }
        if (!notificationService.hasTemplate(TEMPLATE_CODE)) {
            log.warn("退款失败模板未配置，跳过通知: template={}", TEMPLATE_CODE);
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
            return false;
        }
        try {
            MessageView message = notificationService.createMessage(new CreateMessageRequest(
                    tenantId, contact.get().email(), TEMPLATE_CODE,
                    buildPayload(envelope), envelope.eventId().toString()));
            notificationService.sendMessage(message.id());
            return true;
        } catch (org.springframework.dao.DataIntegrityViolationException exception) {
            return false;
        }
    }

    private static String buildPayload(EventEnvelope envelope) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("refundId", envelope.data().get("refundId"));
        values.put("paymentIntentId", envelope.data().get("paymentIntentId"));
        values.put("amount", envelope.data().get("amount"));
        values.put("currency", envelope.data().get("currency"));
        values.put("amountFormatted", NotificationRules.formatMinorAmount(
                envelope.data().get("amount"), envelope.data().get("currency")));
        values.put("error", envelope.data().get("error"));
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
