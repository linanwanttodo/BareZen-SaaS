package com.barezen.saas.notification.delivery;

import com.barezen.saas.notification.service.NotificationRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 仅记录日志的发送实现。
 *
 * <p>日志只包含模板编码与掩码后的收件人，不记录完整邮箱、主题、正文或 payload。
 * 生产环境必须替换为真实的邮件或短信实现，不能使用本实现作为实际发送通道。</p>
 */
@Component("logging")
@Profile("!prod")
@ConditionalOnProperty(prefix = "barezen.notification", name = "provider",
        havingValue = "logging", matchIfMissing = true)
public class LoggingNotificationProvider implements NotificationProvider {

    public static final String NAME = "logging";

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationProvider.class);

    @Override
    public DeliveryResult send(NotificationRequest request) {
        log.info("通知发送（日志通道）: template={}, recipient={}",
                request.templateCode(), NotificationRules.maskRecipient(request.recipient()));
        return DeliveryResult.ok();
    }
}