package com.barezen.saas.subscription.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 结账补偿对账：支付已成功但结账会话未完成的订单补建订阅。
 *
 * <p>渠道回调与买家跳转是两条独立路径，买家支付后关闭页面时回调只更新支付状态。
 * 定时扫描已过期的 OPEN 会话，发现成功支付后按幂等路径完成会话。</p>
 */
@Component
public class CheckoutReconciliationScheduler {

    private static final Logger log = LoggerFactory.getLogger(CheckoutReconciliationScheduler.class);

    private final CheckoutService checkoutService;

    public CheckoutReconciliationScheduler(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @Scheduled(fixedDelayString = "${barezen.subscription.checkout-reconcile-interval-ms:60000}",
            initialDelayString = "${barezen.subscription.checkout-reconcile-initial-delay-ms:30000}")
    public void reconcilePaidCheckouts() {
        try {
            int completed = checkoutService.reconcilePaidSessions();
            if (completed > 0) {
                log.info("结账补偿对账完成订阅 {} 条", completed);
            }
        } catch (RuntimeException exception) {
            log.error("结账补偿对账失败，等待下一轮", exception);
        }
    }
}
