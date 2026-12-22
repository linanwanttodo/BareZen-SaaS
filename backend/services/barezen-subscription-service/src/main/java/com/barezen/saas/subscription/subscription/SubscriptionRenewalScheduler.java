package com.barezen.saas.subscription.subscription;

import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import com.barezen.saas.subscription.service.SubscriptionService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 订阅周期到期与过期处理。
 *
 * <p>按固定间隔扫描到期的 ACTIVE/TRIALING 订阅：计划取消的转为 CANCELED，
 * 其余进入 PAST_DUE；超过宽限期的 PAST_DUE 订阅进入 EXPIRED。</p>
 */
@Component
public class SubscriptionRenewalScheduler {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionRenewalScheduler.class);

    private static final String TASK_NAME = "subscription-renewal";

    private final SubscriptionService subscriptionService;
    private final java.time.Duration gracePeriod;
    private final DatabaseTaskLock taskLock;

    public SubscriptionRenewalScheduler(
            SubscriptionService subscriptionService,
            @org.springframework.beans.factory.annotation.Value(
                    "${barezen.subscription.expire-grace-days:14}")
            long graceDays,
            DatabaseTaskLock taskLock) {
        this.taskLock = taskLock;
        this.subscriptionService = subscriptionService;
        this.gracePeriod = java.time.Duration.ofDays(
                graceDays <= 0 ? 14 : graceDays);
    }

    @Scheduled(fixedDelayString = "${barezen.subscription.due-check-interval-ms:60000}",
            initialDelayString = "${barezen.subscription.due-check-initial-delay-ms:30000}")
    public void processDueSubscriptions() {
        taskLock.runIfAcquired(TASK_NAME, () -> {
            try {
                List<UUID> due = subscriptionService.findDueSubscriptionIds();
                for (UUID subscriptionId : due) {
                    try {
                        subscriptionService.processDueSubscription(subscriptionId);
                    } catch (RuntimeException exception) {
                        log.error("订阅到期处理失败: subscriptionId={}", subscriptionId, exception);
                    }
                }
                List<UUID> expirable = subscriptionService.findExpirableSubscriptionIds(gracePeriod);
                for (UUID subscriptionId : expirable) {
                    try {
                        subscriptionService.expireSubscription(subscriptionId);
                    } catch (RuntimeException exception) {
                        log.error("订阅过期处理失败: subscriptionId={}", subscriptionId, exception);
                    }
                }
            } catch (RuntimeException exception) {
                log.error("订阅到期扫描失败，等待下一轮", exception);
            }
        });
    }
}