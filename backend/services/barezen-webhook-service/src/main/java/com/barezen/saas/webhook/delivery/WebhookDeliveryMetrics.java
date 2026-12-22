package com.barezen.saas.webhook.delivery;

import com.barezen.saas.webhook.service.WebhookRules;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Webhook 投递状态指标。
 *
 * <p>注册 PENDING、SENDING、RETRYING、EXHAUSTED 四个状态的记录数 Gauge，
 * 抓取时查询数据库，供积压与耗尽告警使用。</p>
 */
@Component
public class WebhookDeliveryMetrics {

    private static final List<String> TRACKED_STATUSES = List.of(
            WebhookRules.DELIVERY_PENDING,
            WebhookRules.DELIVERY_SENDING,
            WebhookRules.DELIVERY_RETRYING,
            WebhookRules.DELIVERY_EXHAUSTED);

    public WebhookDeliveryMetrics(WebhookDeliveryRepository deliveryRepository,
                                  MeterRegistry meterRegistry) {
        for (String status : TRACKED_STATUSES) {
            Gauge.builder("barezen.webhook.deliveries", deliveryRepository,
                            repository -> repository.countByStatus(status))
                    .description("Webhook 投递记录数（按状态）")
                    .tag("status", status)
                    .register(meterRegistry);
        }
    }
}
