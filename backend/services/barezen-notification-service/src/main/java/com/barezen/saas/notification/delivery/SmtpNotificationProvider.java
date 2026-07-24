package com.barezen.saas.notification.delivery;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP 邮件渠道。
 *
 * <p>通过 {@code barezen.notification.provider=smtp} 启用，需要配置
 * {@code spring.mail.*} 与发件人地址。失败只返回安全文案，
 * 不记录提供方响应体、收件人完整地址或正文。</p>
 */
@Component("smtp")
@ConditionalOnProperty(prefix = "barezen.notification", name = "provider", havingValue = "smtp")
public class SmtpNotificationProvider implements NotificationProvider {

    public static final String NAME = "smtp";

    private static final Logger log = LoggerFactory.getLogger(SmtpNotificationProvider.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public SmtpNotificationProvider(JavaMailSender mailSender,
                                    @Value("${barezen.notification.from:no-reply@barezen.local}")
                                    String fromAddress,
                                    @Value("${spring.mail.properties.mail.smtp.starttls.enable:false}")
                                    boolean starttlsEnabled,
                                    @Value("${spring.mail.properties.mail.smtp.ssl.enable:false}")
                                    boolean sslEnabled,
                                    Environment environment) {
        if (environment.matchesProfiles("prod") && !starttlsEnabled && !sslEnabled) {
            throw new IllegalStateException(
                    "生产环境 SMTP 必须启用 STARTTLS 或 SSL，拒绝明文投递");
        }
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public DeliveryResult send(NotificationRequest request) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(request.recipient());
            helper.setSubject(request.subject());
            helper.setText(request.body(), false);
            mailSender.send(message);
            return DeliveryResult.ok();
        } catch (MessagingException | RuntimeException exception) {
            log.error("SMTP 发送失败: template={}", request.templateCode());
            return DeliveryResult.failure("邮件渠道暂时不可用");
        }
    }
}