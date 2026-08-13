package com.barezen.saas.payment.service;

import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 失败退款自动重试调度。
 */
@Component
public class RefundRetryScheduler {

    private static final String TASK_NAME = "payment-refund-retry";

    private final DatabaseTaskLock taskLock;

    private static final Logger log = LoggerFactory.getLogger(RefundRetryScheduler.class);

    private final RefundRetryService refundRetryService;
    private final RefundReconciliationService reconciliationService;

    public RefundRetryScheduler(RefundRetryService refundRetryService,
                                RefundReconciliationService reconciliationService,
                                DatabaseTaskLock taskLock) {
        this.taskLock = taskLock;
        this.refundRetryService = refundRetryService;
        this.reconciliationService = reconciliationService;
    }

    @Scheduled(fixedDelayString = "${barezen.payment.refund-retry-interval-ms:60000}",
            initialDelayString = "${barezen.payment.refund-retry-initial-delay-ms:30000}")
    public void retryDueRefunds() {
        if (!taskLock.tryAcquire(TASK_NAME)) {
            return;
        }
        try {
            int retried = refundRetryService.retryDueRefunds();
            int reconciled = reconciliationService.reconcilePending();
            if (retried > 0 || reconciled > 0) {
                log.info("本轮退款处理: 重试 {} 条, 对账 {} 条", retried, reconciled);
            }
        } catch (RuntimeException exception) {
            log.error("退款自动重试扫描失败，等待下一轮", exception);
        } finally {
            taskLock.release(TASK_NAME);
        }
    }
}
