package com.barezen.saas.subscription.subscription;

import com.barezen.saas.subscription.service.SubscriptionService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 订阅周期到期处理。
 *
 * <p>按固定间隔扫描到期的 ACTIVE 订阅，逐条在独立事务中处理：
 * 计划取消的转为 CANCELED，其余进入 PAST_DUE，等待新的结账或人工处理。</p>
 */
@Component
public class SubscriptionRenewalScheduler {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionRenewalScheduler.class);

    private final SubscriptionService subscriptionService;

    public SubscriptionRenewalScheduler(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @Scheduled(fixedDelayString = "${barezen.subscription.due-check-interval-ms:60000}",
            initialDelayString = "${barezen.subscription.due-check-initial-delay-ms:30000}")
    public void processDueSubscriptions() {
        try {
            List<UUID> due = subscriptionService.findDueSubscriptionIds();
            for (UUID subscriptionId : due) {
                try {
                    subscriptionService.processDueSubscription(subscriptionId);
                } catch (RuntimeException exception) {
                    log.error("订阅到期处理失败: subscriptionId={}", subscriptionId, exception);
                }
            }
        } catch (RuntimeException exception) {
            log.error("订阅到期扫描失败，等待下一轮", exception);
        }
    }
}