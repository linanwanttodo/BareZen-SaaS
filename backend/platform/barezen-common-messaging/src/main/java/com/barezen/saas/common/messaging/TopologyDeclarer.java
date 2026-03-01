package com.barezen.saas.common.messaging;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/**
 * 消息拓扑声明。
 *
 * <p>业务队列带死信参数指向 {@code barezen.events.dlx}；DLQ 设置 14 天 TTL
 * 且不再设置死信交换机，避免死信循环。声明由使用方的 ConnectionFactory 执行，
 * 本类只构造定义，便于在测试里做断言。</p>
 */
public final class TopologyDeclarer {

    /** DLQ 消息保留 14 天，到期由运维归档。 */
    public static final long DLQ_TTL_MILLIS = 1_209_600_000L;

    /**
     * 业务交换机：topic、durable、不自动删除。
     */
    public static TopicExchange eventsExchange() {
        return ExchangeBuilder.topicExchange(TopologyNames.EVENTS_EXCHANGE)
                .durable(true)
                .build();
    }

    /**
     * 死信交换机：topic、durable、不自动删除。
     */
    public static TopicExchange dlxExchange() {
        return ExchangeBuilder.topicExchange(TopologyNames.DLX_EXCHANGE)
                .durable(true)
                .build();
    }

    /**
     * 消费者业务队列：durable、非排他、不自动删除，死信路由到该消费者的 DLQ。
     */
    public static Queue consumerQueue(String consumerService, String purpose) {
        return QueueBuilder.durable(TopologyNames.consumerQueue(consumerService, purpose))
                .deadLetterExchange(TopologyNames.DLX_EXCHANGE)
                .deadLetterRoutingKey(TopologyNames.deadLetterRoutingKey(consumerService, purpose))
                .build();
    }

    /**
     * 消费者死信队列：durable、14 天 TTL、不再设置死信交换机。
     */
    public static Queue deadLetterQueue(String consumerService, String purpose) {
        return QueueBuilder.durable(TopologyNames.deadLetterQueue(consumerService, purpose))
                .ttl((int) DLQ_TTL_MILLIS)
                .build();
    }

    /**
     * 业务队列到业务交换机的绑定。
     */
    public static Binding bindConsumerQueue(String consumerService, String purpose, String routingKey) {
        return BindingBuilder.bind(consumerQueue(consumerService, purpose))
                .to(eventsExchange())
                .with(routingKey);
    }

    /**
     * DLQ 到死信交换机的绑定，binding key 为 dlq.&lt;consumer-service&gt;.&lt;purpose&gt;。
     */
    public static Binding bindDeadLetterQueue(String consumerService, String purpose) {
        return BindingBuilder.bind(deadLetterQueue(consumerService, purpose))
                .to(dlxExchange())
                .with(TopologyNames.deadLetterRoutingKey(consumerService, purpose));
    }
}
