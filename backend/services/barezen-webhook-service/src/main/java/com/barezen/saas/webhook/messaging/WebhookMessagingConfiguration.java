package com.barezen.saas.webhook.messaging;

import com.barezen.saas.common.messaging.TopologyDeclarer;
import com.barezen.saas.common.messaging.TopologyNames;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Webhook 事件消费拓扑。
 *
 * <p>支付成功事件进入本服务独立队列，失败进入对应死信队列。
 * 未启用事件消费时不声明任何队列，便于测试与离线运行。</p>
 */
@Configuration
@ConditionalOnProperty(name = "barezen.webhook.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class WebhookMessagingConfiguration {

    public static final String CONSUMER_SERVICE = "webhook-service";
    public static final String PAYMENT_PURPOSE = "payment-succeeded";
    public static final String SUBSCRIPTION_PURPOSE = "subscription-events";
    public static final String SUBSCRIPTION_PATTERN = "subscription.subscription.*";

    @Bean
    public RabbitAdmin webhookRabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    @Bean
    public TopicExchange barezenEventsExchange() {
        return TopologyDeclarer.eventsExchange();
    }

    @Bean
    public TopicExchange barezenDlxExchange() {
        return TopologyDeclarer.dlxExchange();
    }

    @Bean
    public Queue paymentSucceededQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }

    @Bean
    public Queue paymentSucceededDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }

    @Bean
    public Binding paymentSucceededBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE,
                PaymentEventListener.EVENT_PREFIX + "#");
    }

    @Bean
    public Binding paymentSucceededDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }

    @Bean
    public Queue subscriptionEventsQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Queue subscriptionEventsDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Binding subscriptionEventsBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE,
                SUBSCRIPTION_PATTERN);
    }

    @Bean
    public Binding subscriptionEventsDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    /**
     * 队列名对外暴露，监听器与配置共用同一来源。
     */
    public static String queueName() {
        return TopologyNames.consumerQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }
}