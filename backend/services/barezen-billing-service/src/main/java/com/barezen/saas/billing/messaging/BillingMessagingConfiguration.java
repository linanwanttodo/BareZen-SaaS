package com.barezen.saas.billing.messaging;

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
 * 账单服务事件消费拓扑。
 *
 * <p>订阅创建事件进入独立队列，失败进入死信队列。
 * 关闭事件开关时不声明任何队列，便于测试与离线运行。</p>
 */
@Configuration
@ConditionalOnProperty(name = "barezen.billing.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class BillingMessagingConfiguration {

    public static final String CONSUMER_SERVICE = "billing-service";
    public static final String SUBSCRIPTION_PURPOSE = "subscription-created";

    @Bean
    public RabbitAdmin billingRabbitAdmin(ConnectionFactory connectionFactory) {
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
    public Queue subscriptionCreatedQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Queue subscriptionCreatedDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Binding subscriptionCreatedBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE,
                SubscriptionCreatedListener.EVENT_TYPE);
    }

    @Bean
    public Binding subscriptionCreatedDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    /**
     * 队列名与监听器共用同一来源。
     */
    public static String queueName() {
        return TopologyNames.consumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }
}