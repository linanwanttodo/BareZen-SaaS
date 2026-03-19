package com.barezen.saas.notification.delivery;

/**
 * 待发送通知内容。payload 为业务附加文本，不参与发送抽象。
 *
 * @param templateCode 模板编码
 * @param recipient    收件人邮箱
 * @param subject      模板主题
 * @param body         模板正文
 */
public record NotificationRequest(
        String templateCode,
        String recipient,
        String subject,
        String body) {
}