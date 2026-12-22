package com.barezen.saas.notification.messaging;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyDeclarer;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.common.web.scheduling.DatabaseTaskLock;
import com.rabbitmq.client.GetResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * 通知死信队列重放在真实 RabbitMQ 上的行为。
 *
 * <p>声明通知支付成功队列与 DLQ，投递消息后拒绝使其进入 DLQ，验证调度器
 * 按 x-event-type 重发回业务交换机、消费队列重新收到原消息、DLQ 深度指标归零；
 * 超过 x-death 上限的消息留在 DLQ 并轮转到队尾。无 Docker 自动跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class NotificationDlqReplayRabbitIT {

    private static final String USER = "barezen";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final String PURPOSE = "payment-succeeded";
    private static final String QUEUE =
            TopologyNames.consumerQueue("notification-service", PURPOSE);
    private static final String DLQ =
            TopologyNames.deadLetterQueue("notification-service", PURPOSE);

    @Container
    static final GenericContainer<?> RABBIT =
            new GenericContainer<>(DockerImageName.parse("rabbitmq:4.0.5-management-alpine"))
                    .withExposedPorts(5672)
                    .withEnv("RABBITMQ_DEFAULT_USER", USER)
                    .withEnv("RABBITMQ_DEFAULT_PASS", PASSWORD)
                    .waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1))
                    .withStartupTimeout(Duration.ofSeconds(90));

    private static CachingConnectionFactory connectionFactory;
    private static RabbitAdmin admin;
    private static RabbitTemplate template;

    @BeforeAll
    static void setUpBroker() {
        connectionFactory = new CachingConnectionFactory(RABBIT.getHost(),
                RABBIT.getMappedPort(5672));
        connectionFactory.setUsername(USER);
        connectionFactory.setPassword(PASSWORD);
        admin = new RabbitAdmin(connectionFactory);
        template = new RabbitTemplate(connectionFactory);
        admin.declareExchange(TopologyDeclarer.eventsExchange());
        admin.declareExchange(TopologyDeclarer.dlxExchange());
        Queue consumerQueue = TopologyDeclarer.consumerQueue("notification-service", PURPOSE);
        admin.declareQueue(consumerQueue);
        admin.declareQueue(TopologyDeclarer.deadLetterQueue("notification-service", PURPOSE));
        admin.declareBinding(TopologyDeclarer.bindConsumerQueue(
                "notification-service", PURPOSE, "payment.intent.succeeded"));
        admin.declareBinding(TopologyDeclarer.bindDeadLetterQueue(
                "notification-service", PURPOSE));
    }

    @AfterAll
    static void tearDownBroker() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @BeforeEach
    void purgeQueues() {
        admin.purgeQueue(QUEUE, false);
        admin.purgeQueue(DLQ, false);
    }

    @Test
    void replaysDeadLetterBackToConsumerQueue() throws Exception {
        byte[] body = ("{\"event_id\":\"" + UUID.randomUUID() + "\"}").getBytes(
                StandardCharsets.UTF_8);
        publishAndDeadLetter(body);
        awaitQueueCount(QUEUE, 0);
        awaitQueueCount(DLQ, 1);

        SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
        NotificationDlqReplayScheduler scheduler = new NotificationDlqReplayScheduler(
                template, admin, mock(DatabaseTaskLock.class), meterRegistry, 24);
        assertEquals(1.0, meterRegistry.get("barezen.notification.dlq.messages")
                .tag("queue", DLQ).gauge().value(), 0.001);

        assertEquals(1, scheduler.replayDueMessages(), "DLQ 中的消息应被重放一次");

        awaitQueueCount(DLQ, 0);
        awaitQueueCount(QUEUE, 1);
        GetResponse replayed = template.execute(channel -> {
            GetResponse response = channel.basicGet(QUEUE, false);
            if (response != null) {
                channel.basicAck(response.getEnvelope().getDeliveryTag(), false);
            }
            return response;
        });
        assertNotNull(replayed, "重放后消费队列应收到消息");
        assertArrayEquals(body, replayed.getBody(), "重放消息内容应保持不变");
        assertEquals("payment.intent.succeeded",
                String.valueOf(replayed.getProps().getHeaders()
                        .get(EventMessages.HEADER_EVENT_TYPE)),
                "重放消息应保留事件类型头");
        assertEquals(0.0, meterRegistry.get("barezen.notification.dlq.messages")
                .tag("queue", DLQ).gauge().value(), 0.001);
    }

    @Test
    void leavesMessageInDlqWhenMaxDeathsReached() throws Exception {
        byte[] body = ("{\"event_id\":\"" + UUID.randomUUID() + "\"}").getBytes(
                StandardCharsets.UTF_8);
        publishAndDeadLetter(body);
        awaitQueueCount(DLQ, 1);

        NotificationDlqReplayScheduler scheduler = new NotificationDlqReplayScheduler(
                template, admin, mock(DatabaseTaskLock.class), new SimpleMeterRegistry(), 1);

        assertEquals(0, scheduler.replayDueMessages(), "达到上限的消息不应重放");
        awaitQueueCount(QUEUE, 0);
        awaitQueueCount(DLQ, 1);
    }

    private static void publishAndDeadLetter(byte[] body) {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setHeader(EventMessages.HEADER_EVENT_TYPE, "payment.intent.succeeded");
        template.send(TopologyNames.EVENTS_EXCHANGE, "payment.intent.succeeded",
                new Message(body, props));
        awaitQueueCount(QUEUE, 1);
        template.execute(channel -> {
            GetResponse response = channel.basicGet(QUEUE, false);
            assertNotNull(response);
            channel.basicReject(response.getEnvelope().getDeliveryTag(), false);
            return null;
        });
    }

    private static void awaitQueueCount(String queue, long expected) {
        long deadline = System.currentTimeMillis() + 10_000;
        long actual = -1;
        while (System.currentTimeMillis() < deadline) {
            var info = admin.getQueueInfo(queue);
            actual = info == null ? 0 : info.getMessageCount();
            if (actual == expected) {
                return;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("等待队列数量被中断", exception);
            }
        }
        throw new AssertionError("队列 " + queue + " 消息数应为 " + expected + "，实际 " + actual);
    }
}
