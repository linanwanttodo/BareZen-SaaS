package com.barezen.saas.common.messaging;

/**
 * 消息拓扑命名。
 *
 * <p>统一使用两个 Topic Exchange：业务交换机与死信交换机。
 * Routing Key 全小写点分隔，队列按消费者独立命名，禁止多服务共享队列。</p>
 */
public final class TopologyNames {

    /** 业务交换机，type=topic，durable。 */
    public static final String EVENTS_EXCHANGE = "barezen.events";

    /** 死信交换机，type=topic，durable。 */
    public static final String DLX_EXCHANGE = "barezen.events.dlx";

    /**
     * 消费者业务队列名：barezen.&lt;consumer-service&gt;.&lt;purpose&gt;。
     */
    public static String consumerQueue(String consumerService, String purpose) {
        return "barezen." + consumerService + "." + purpose;
    }

    /**
     * 消费者死信队列名：barezen.&lt;consumer-service&gt;.&lt;purpose&gt;.dlq。
     */
    public static String deadLetterQueue(String consumerService, String purpose) {
        return consumerQueue(consumerService, purpose) + ".dlq";
    }

    /**
     * 死信路由键：dlq.&lt;consumer-service&gt;.&lt;purpose&gt;。
     */
    public static String deadLetterRoutingKey(String consumerService, String purpose) {
        return "dlq." + consumerService + "." + purpose;
    }

    /**
     * 一次性测试队列名，验证拓扑后立即删除，不作为常驻业务队列。
     */
    public static String ephemeralTestQueue(String suffix) {
        return "barezen.test." + suffix;
    }

    private TopologyNames() {
    }
}
