package com.barezen.saas.entitlement.messaging;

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
 * 权益服务事件消费拓扑。
 */
@Configuration
@ConditionalOnProperty(name = "barezen.entitlement.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class EntitlementMessagingConfiguration {

    public static final String CONSUMER_SERVICE = "entitlement-service";
    public static final String PURPOSE = "subscription-entitlements";
    public static final String PATTERN = "subscription.subscription.*";
    public static final String REFUND_PURPOSE = "payment-refunds";

    @Bean
    public RabbitAdmin entitlementRabbitAdmin(ConnectionFactory connectionFactory) {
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
    public Queue refundSucceededEntitlementQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue refundSucceededEntitlementDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Binding refundSucceededEntitlementBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, REFUND_PURPOSE,
                RefundSucceededListener.EVENT_TYPE);
    }

    @Bean
    public Binding refundSucceededEntitlementDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, REFUND_PURPOSE);
    }

    @Bean
    public Queue subscriptionEntitlementQueue() {
        return TopologyDeclarer.consumerQueue(CONSUMER_SERVICE, PURPOSE);
    }

    @Bean
    public Queue subscriptionEntitlementDeadLetterQueue() {
        return TopologyDeclarer.deadLetterQueue(CONSUMER_SERVICE, PURPOSE);
    }

    @Bean
    public Binding subscriptionEntitlementBinding() {
        return TopologyDeclarer.bindConsumerQueue(CONSUMER_SERVICE, PURPOSE, PATTERN);
    }

    @Bean
    public Binding subscriptionEntitlementDeadLetterBinding() {
        return TopologyDeclarer.bindDeadLetterQueue(CONSUMER_SERVICE, PURPOSE);
    }

    public static String queueName() {
        return TopologyNames.consumerQueue(CONSUMER_SERVICE, PURPOSE);
    }
}
