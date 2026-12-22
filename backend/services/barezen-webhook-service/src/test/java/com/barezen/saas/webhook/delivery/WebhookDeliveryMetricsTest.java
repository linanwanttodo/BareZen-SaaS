package com.barezen.saas.webhook.delivery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

/**
 * Webhook 投递状态指标：Gauge 抓取时返回对应状态的数量。
 */
class WebhookDeliveryMetricsTest {

    @Test
    void reportsDeliveryCountsByStatus() {
        WebhookDeliveryRepository repository = mock(WebhookDeliveryRepository.class);
        when(repository.countByStatus("PENDING")).thenReturn(2L);
        when(repository.countByStatus("SENDING")).thenReturn(1L);
        when(repository.countByStatus("RETRYING")).thenReturn(5L);
        when(repository.countByStatus("EXHAUSTED")).thenReturn(3L);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        new WebhookDeliveryMetrics(repository, registry);

        assertEquals(2.0, gauge(registry, "PENDING"), 0.001);
        assertEquals(1.0, gauge(registry, "SENDING"), 0.001);
        assertEquals(5.0, gauge(registry, "RETRYING"), 0.001);
        assertEquals(3.0, gauge(registry, "EXHAUSTED"), 0.001);
    }

    private static double gauge(SimpleMeterRegistry registry, String status) {
        return registry.get("barezen.webhook.deliveries")
                .tag("status", status).gauge().value();
    }
}
