package com.barezen.saas.payment.messaging;

import com.barezen.saas.common.messaging.TopologyDeclarer;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 支付服务消息配置。
 *
 * <p>声明统一业务交换机与死信交换机，供拓扑验证使用。
 * 生产端只发布事件，不创建常驻业务队列，交换机声明保持幂等。</p>
 */
@Configuration
public class PaymentMessagingConfiguration {

    @Bean
    public RabbitAdmin paymentRabbitAdmin(ConnectionFactory connectionFactory) {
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
