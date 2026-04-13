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
    public static final String SUBSCRIPTION_PURPOSE = "subscription-invoices";
    public static final String SUBSCRIPTION_PATTERN = "subscription.subscription.*";
    public static final String REFUND_PURPOSE = "payment-refunds";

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
    public Queue refundBillingQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue refundBillingDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Binding refundBillingBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE,
                RefundSucceededBillingListener.EVENT_TYPE);
    }

    @Bean
    public Binding refundBillingDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue subscriptionInvoiceQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Queue subscriptionInvoiceDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    @Bean
    public Binding subscriptionInvoiceBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE,
                SUBSCRIPTION_PATTERN);
    }

    @Bean
    public Binding subscriptionInvoiceDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }

    /**
     * 队列名与监听器共用同一来源。
     */
    public static String queueName() {
        return TopologyNames.consumerQueue(CONSUMER_SERVICE, SUBSCRIPTION_PURPOSE);
    }
}