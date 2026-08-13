package com.barezen.saas.payment.service;

import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 支付意图过期回收：超过确认窗口的待确认意图由服务取消，避免长期挂起。
 */
@Component
public class PaymentIntentExpiryScheduler {

    private static final String TASK_NAME = "payment-intent-expiry";

    private final DatabaseTaskLock taskLock;

    private static final Logger log = LoggerFactory.getLogger(PaymentIntentExpiryScheduler.class);

    private final PaymentService paymentService;

    public PaymentIntentExpiryScheduler(PaymentService paymentService,
                                       DatabaseTaskLock taskLock) {
        this.paymentService = paymentService;
        this.taskLock = taskLock;
    }

    @Scheduled(fixedDelayString = "${barezen.payment.intent-expiry-interval-ms:300000}",
            initialDelayString = "${barezen.payment.intent-expiry-initial-delay-ms:60000}")
    public void expireDueIntents() {
        if (!taskLock.tryAcquire(TASK_NAME)) {
            return;
        }
        try {
            int expired = paymentService.expireDueIntents();
            if (expired > 0) {
                log.info("已取消过期支付意图 {} 条", expired);
            }
        } catch (RuntimeException exception) {
            log.error("支付意图过期扫描失败，等待下一轮", exception);
        } finally {
            taskLock.release(TASK_NAME);
        }
    }
}
