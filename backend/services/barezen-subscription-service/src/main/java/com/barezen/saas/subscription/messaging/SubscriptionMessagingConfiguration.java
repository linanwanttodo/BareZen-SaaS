package com.barezen.saas.subscription.messaging;

import com.barezen.saas.common.messaging.TopologyDeclarer;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 订阅服务消息配置。
 *
 * <p>声明统一业务交换机与死信交换机；订阅事件在事务提交后发布。</p>
 */
@Configuration
public class SubscriptionMessagingConfiguration {

    @Bean
    public RabbitAdmin subscriptionRabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    @Bean
    public org.springframework.amqp.core.TopicExchange barezenEventsExchange() {
        return TopologyDeclarer.eventsExchange();
    }

    @Bean
    public org.springframework.amqp.core.TopicExchange barezenDlxExchange() {
        return TopologyDeclarer.dlxExchange();
    }
}