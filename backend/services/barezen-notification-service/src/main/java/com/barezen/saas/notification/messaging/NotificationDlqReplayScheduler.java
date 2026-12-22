package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.GetResponse;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 通知死信队列自动重放与积压指标。
 *
 * <p>消费者线程内短重试耗尽后消息进入各目的 DLQ；本调度器按固定间隔从 DLQ
 * 取出消息，按 x-event-type 重新发布回业务交换机，让消费者再次处理。
 * x-death 累计次数达到上限的消息留在 DLQ 并轮转到队尾，避免阻塞其他消息，
 * 同时由 DLQ 深度指标触发告警。停用事件消费时不注册本组件。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class NotificationDlqReplayScheduler {

    private static final Logger log = LoggerFactory.getLogger(NotificationDlqReplayScheduler.class);
    private static final String TASK_NAME = "notification-dlq-replay";
    private static final int MAX_PER_QUEUE = 50;
    private static final List<String> PURPOSES = List.of(
            NotificationMessagingConfiguration.PAYMENT_PURPOSE,
            NotificationMessagingConfiguration.SUBSCRIPTION_PURPOSE,
            NotificationMessagingConfiguration.REFUND_PURPOSE,
            NotificationMessagingConfiguration.REFUND_FAILED_PURPOSE);

    private final RabbitTemplate rabbitTemplate;
    private final RabbitAdmin rabbitAdmin;
    private final DatabaseTaskLock taskLock;
    private final int maxReplayDeaths;

    enum ReplayOutcome {
        EMPTY,
        REPLAYED,
        SKIPPED
    }

    public NotificationDlqReplayScheduler(RabbitTemplate rabbitTemplate,
                                          RabbitAdmin rabbitAdmin,
                                          DatabaseTaskLock taskLock,
                                          MeterRegistry meterRegistry,
                                          @Value("${barezen.notification.dlq-max-replay-deaths:24}")
                                          int maxReplayDeaths) {
        this.rabbitTemplate = rabbitTemplate;
        this.rabbitAdmin = rabbitAdmin;
        this.taskLock = taskLock;
        this.maxReplayDeaths = Math.max(1, maxReplayDeaths);
        for (String purpose : PURPOSES) {
            String dlq = TopologyNames.deadLetterQueue(
                    NotificationMessagingConfiguration.CONSUMER_SERVICE, purpose);
            Gauge.builder("barezen.notification.dlq.messages", rabbitAdmin, admin -> {
                        try {
                            QueueInformation info = admin.getQueueInfo(dlq);
                            return info == null ? 0.0 : info.getMessageCount();
                        } catch (RuntimeException exception) {
                            return 0.0;
                        }
                    })
                    .description("通知死信队列消息数")
                    .tag("queue", dlq)
                    .tag("purpose", purpose)
                    .register(meterRegistry);
        }
    }

    @Scheduled(fixedDelayString = "${barezen.notification.dlq-replay-interval-ms:300000}",
            initialDelayString = "${barezen.notification.dlq-replay-initial-delay-ms:60000}")
    public void replayDeadLetters() {
        taskLock.runIfAcquired(TASK_NAME, () -> {
            try {
                int replayed = replayDueMessages();
                if (replayed > 0) {
                    log.info("自动重放通知死信 {} 条", replayed);
                }
            } catch (RuntimeException exception) {
                log.error("通知死信重放失败，等待下一轮", exception);
            }
        });
    }

    /**
     * 依次检查每个通知 DLQ，返回本轮重新投递回业务交换机的消息数。
     */
    public int replayDueMessages() {
        int replayed = 0;
        for (String purpose : PURPOSES) {
            replayed += replayQueue(purpose);
        }
        return replayed;
    }

    int replayQueue(String purpose) {
        String dlq = TopologyNames.deadLetterQueue(
                NotificationMessagingConfiguration.CONSUMER_SERVICE, purpose);
        QueueInformation info;
        try {
            info = rabbitAdmin.getQueueInfo(dlq);
        } catch (RuntimeException exception) {
            log.warn("查询通知死信队列失败: queue={}", dlq, exception);
            return 0;
        }
        if (info == null || info.getMessageCount() <= 0) {
            return 0;
        }
        String dlqRoutingKey = TopologyNames.deadLetterRoutingKey(
                NotificationMessagingConfiguration.CONSUMER_SERVICE, purpose);
        int inspected = (int) Math.min(info.getMessageCount(), MAX_PER_QUEUE);
        int replayed = 0;
        for (int index = 0; index < inspected; index++) {
            ReplayOutcome outcome = rabbitTemplate.execute(
                    channel -> replayOne(channel, dlq, dlqRoutingKey));
            if (outcome == null || outcome == ReplayOutcome.EMPTY) {
                break;
            }
            if (outcome == ReplayOutcome.REPLAYED) {
                replayed++;
            }
        }
        return replayed;
    }

    /**
     * 取出 DLQ 头部一条消息：未超过重放上限时按事件类型发回业务交换机，
     * 超过上限或无法确定路由键时发回 DLQ 队尾等待人工处理。
     */
    ReplayOutcome replayOne(Channel channel, String dlq, String dlqRoutingKey)
            throws IOException {
        GetResponse response = channel.basicGet(dlq, false);
        if (response == null) {
            return ReplayOutcome.EMPTY;
        }
        long deliveryTag = response.getEnvelope().getDeliveryTag();
        AMQP.BasicProperties props = response.getProps();
        Map<String, Object> headers = props.getHeaders();
        byte[] body = response.getBody();
        int deaths = deathCount(headers);
        String routingKey = replayRoutingKey(headers);
        if (deaths >= maxReplayDeaths || routingKey == null) {
            channel.basicPublish(TopologyNames.DLX_EXCHANGE, dlqRoutingKey, props, body);
            channel.basicAck(deliveryTag, false);
            return ReplayOutcome.SKIPPED;
        }
        channel.basicPublish(TopologyNames.EVENTS_EXCHANGE, routingKey, props, body);
        channel.basicAck(deliveryTag, false);
        return ReplayOutcome.REPLAYED;
    }

    static int deathCount(Map<String, Object> headers) {
        if (headers == null) {
            return 0;
        }
        Object raw = headers.get("x-death");
        if (!(raw instanceof List<?> deaths)) {
            return 0;
        }
        int total = 0;
        for (Object item : deaths) {
            if (item instanceof Map<?, ?> entry) {
                Object count = entry.get("count");
                if (count instanceof Number number) {
                    total += number.intValue();
                }
            }
        }
        return total;
    }

    static String replayRoutingKey(Map<String, Object> headers) {
        if (headers == null) {
            return null;
        }
        String eventType = headerText(headers.get(EventMessages.HEADER_EVENT_TYPE));
        if (eventType != null && !eventType.isBlank()) {
            return eventType;
        }
        Object raw = headers.get("x-death");
        if (raw instanceof List<?> deaths) {
            for (Object item : deaths) {
                if (item instanceof Map<?, ?> entry) {
                    Object routingKeys = entry.get("routing-keys");
                    if (routingKeys instanceof List<?> keys && !keys.isEmpty()) {
                        String key = headerText(keys.get(0));
                        if (key != null && !key.isBlank()) {
                            return key;
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * AMQP 长字符串头在 Java 客户端中可能是 LongString，而不是 String。
     */
    private static String headerText(Object value) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof com.rabbitmq.client.LongString text) {
            return text.toString();
        }
        return null;
    }
}
