package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.TopologyDeclarer;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 通知服务消息配置。
 *
 * <p>声明统一业务交换机与死信交换机，供拓扑验证使用。
 * 骨架阶段不创建常驻业务队列，也不注册真实消费者；
 * 消费者与 Inbox 幂等在业务阶段实现。</p>
 */
@Configuration
public class NotificationMessagingConfiguration {

    @Bean
    public RabbitAdmin notificationRabbitAdmin(ConnectionFactory connectionFactory) {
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
