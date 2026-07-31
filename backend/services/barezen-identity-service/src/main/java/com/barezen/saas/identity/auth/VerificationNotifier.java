package com.barezen.saas.identity.auth;

/**
 * 邮箱验证邮件发送。实现失败只记录日志，不影响注册结果。
 */
public interface VerificationNotifier {

    void send(VerificationMail mail);
}