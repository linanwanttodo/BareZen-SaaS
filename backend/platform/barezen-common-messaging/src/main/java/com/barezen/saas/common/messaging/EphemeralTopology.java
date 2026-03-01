package com.barezen.saas.common.messaging;

import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

/**
 * 一次性测试队列。
 *
 * <p>骨架阶段用一次性队列验证持久化、手动 ACK、DLX 路由和序列化。
 * 该队列不是业务常驻队列，验证完成后必须删除，不允许长期保留。</p>
 */
public final class EphemeralTopology {

    private final String suffix;
    private final Queue businessQueue;
    private final Queue deadLetterQueue;
    private final List<Binding> bindings;

    public EphemeralTopology(String suffix) {
        this.suffix = suffix;
        this.businessQueue = TopologyDeclarer.consumerQueue("test", suffix);
        this.deadLetterQueue = TopologyDeclarer.deadLetterQueue("test", suffix);
        this.bindings = List.of(
                BindingBuilder.bind(businessQueue)
                        .to(TopologyDeclarer.eventsExchange())
                        .with("test." + suffix),
                BindingBuilder.bind(deadLetterQueue)
                        .to(TopologyDeclarer.dlxExchange())
                        .with(TopologyNames.deadLetterRoutingKey("test", suffix)));
    }

    public String suffix() {
        return suffix;
    }

    public Queue businessQueue() {
        return businessQueue;
    }

    public Queue deadLetterQueue() {
        return deadLetterQueue;
    }

    public List<Binding> bindings() {
        return bindings;
    }
}
