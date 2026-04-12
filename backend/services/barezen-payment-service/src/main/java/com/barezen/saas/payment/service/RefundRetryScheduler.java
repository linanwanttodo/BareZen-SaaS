package com.barezen.saas.payment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 失败退款自动重试调度。
 */
@Component
public class RefundRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefundRetryScheduler.class);

    private final RefundRetryService refundRetryService;

    public RefundRetryScheduler(RefundRetryService refundRetryService) {
        this.refundRetryService = refundRetryService;
    }

    @Scheduled(fixedDelayString = "${barezen.payment.refund-retry-interval-ms:60000}",
            initialDelayString = "${barezen.payment.refund-retry-initial-delay-ms:30000}")
    public void retryDueRefunds() {
        try {
            int retried = refundRetryService.retryDueRefunds();
            if (retried > 0) {
                log.info("本轮自动重试失败退款 {} 条", retried);
            }
        } catch (RuntimeException exception) {
            log.error("退款自动重试扫描失败，等待下一轮", exception);
        }
    }
}
