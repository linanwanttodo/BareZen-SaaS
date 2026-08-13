package com.barezen.saas.webhook.delivery;

import com.barezen.saas.webhook.service.WebhookService;
import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 重试调度器。
 *
 * <p>按固定间隔扫描到达重试时间的投递；单条失败不影响其他记录，
 * 下一轮会再次扫描。扫描批次有上限，避免一次任务占用过多时间。</p>
 */
@Component
public class WebhookRetryScheduler {

    private static final String TASK_NAME = "webhook-retry";

    private final DatabaseTaskLock taskLock;

    private static final Logger log = LoggerFactory.getLogger(WebhookRetryScheduler.class);

    private final WebhookService webhookService;

    public WebhookRetryScheduler(WebhookService webhookService,
                                DatabaseTaskLock taskLock) {
        this.taskLock = taskLock;
        this.webhookService = webhookService;
    }

    @Scheduled(fixedDelayString = "${barezen.webhook.retry-interval-ms:5000}",
            initialDelayString = "${barezen.webhook.retry-initial-delay-ms:10000}")
    public void retryDueDeliveries() {
        if (!taskLock.tryAcquire(TASK_NAME)) {
            return;
        }
        try {
            int recovered = webhookService.recoverStaleDeliveries();
            if (recovered > 0) {
                log.warn("回收超时的发送中投递 {} 条", recovered);
            }
            int attempted = webhookService.retryDueDeliveries();
            if (attempted > 0) {
                log.info("本轮重试投递 {} 条", attempted);
            }
        } catch (RuntimeException exception) {
            log.error("重试扫描失败，等待下一轮", exception);
        } finally {
            taskLock.release(TASK_NAME);
        }
    }
}