package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.TopologyDeclarer;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.notification.service.RefundFailureNotificationService;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 通知事件消费拓扑。
 *
 * <p>支付成功事件进入本服务独立队列，失败进入死信队列。
 * 未启用事件消费时不声明任何队列，便于测试与离线运行。</p>
 */
@Configuration
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class NotificationMessagingConfiguration {

    public static final String CONSUMER_SERVICE = "notification-service";
    public static final String PAYMENT_PURPOSE = "payment-succeeded";
    public static final String SUBSCRIPTION_PURPOSE = "subscription-created";
    public static final String REFUND_PURPOSE = "refund-succeeded";
    public static final String REFUND_FAILED_PURPOSE = "refund-failed";

    @Bean
    public RabbitAdmin notificationRabbitAdmin(ConnectionFactory connectionFactory) {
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
                PaymentSucceededNotificationListener.EVENT_TYPE);
    }

    @Bean
    public Binding paymentSucceededDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }

    @Bean
    public Queue refundSucceededQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue refundSucceededDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Binding refundSucceededBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE,
                RefundSucceededNotificationListener.EVENT_TYPE);
    }

    @Bean
    public Binding refundSucceededDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue refundFailedQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, REFUND_FAILED_PURPOSE);
    }

    @Bean
    public Queue refundFailedDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, REFUND_FAILED_PURPOSE);
    }

    @Bean
    public Binding refundFailedBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, REFUND_FAILED_PURPOSE,
                RefundFailureNotificationService.EVENT_TYPE);
    }

    @Bean
    public Binding refundFailedDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, REFUND_FAILED_PURPOSE);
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
                SubscriptionCreatedNotificationListener.EVENT_TYPE);
    }

    @Bean
    public Binding subscriptionCreatedDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    /**
     * 队列名与监听器共用同一来源。
     */
    public static String queueName() {
        return TopologyNames.consumerQueue(CONSUMER_SERVICE, PAYMENT_PURPOSE);
    }
}