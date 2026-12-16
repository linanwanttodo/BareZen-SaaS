package com.barezen.saas.notification.messaging;

import com.barezen.saas.notification.service.NotificationService;
import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 通知发送状态回收。
 *
 * <p>发送中的消息超过十分钟仍未落结果时标记为失败，避免永久停留在 SENDING。</p>
 */
@Component
public class NotificationRecoveryScheduler {

    private static final String TASK_NAME = "notification-recovery";

    private final DatabaseTaskLock taskLock;

    private static final Logger log = LoggerFactory.getLogger(NotificationRecoveryScheduler.class);

    private final NotificationService notificationService;

    public NotificationRecoveryScheduler(NotificationService notificationService,
                                        DatabaseTaskLock taskLock) {
        this.notificationService = notificationService;
        this.taskLock = taskLock;
    }

    @Scheduled(fixedDelayString = "${barezen.notification.recovery-interval-ms:60000}",
            initialDelayString = "${barezen.notification.recovery-initial-delay-ms:30000}")
    public void recoverStaleSending() {
        if (!taskLock.tryAcquire(TASK_NAME)) {
            return;
        }
        try {
            int recovered = notificationService.recoverStaleSending();
            if (recovered > 0) {
                log.warn("回收超时的发送中通知 {} 条", recovered);
            }
            int retried = notificationService.retryFailed();
            if (retried > 0) {
                log.info("重试失败通知 {} 条", retried);
            }
        } catch (RuntimeException exception) {
            log.error("通知状态回收失败，等待下一轮", exception);
        } finally {
            taskLock.release(TASK_NAME);
        }
    }
}
