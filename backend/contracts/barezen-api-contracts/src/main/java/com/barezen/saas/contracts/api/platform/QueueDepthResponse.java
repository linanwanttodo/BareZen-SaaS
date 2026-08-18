package com.barezen.saas.contracts.api.platform;

import java.time.Instant;
import java.util.List;

/**
 * 队列深度聚合响应。
 *
 * <p>只返回队列名、消息数与消费者数，不包含节点地址、连接信息或消息内容。</p>
 *
 * @param queues    队列列表
 * @param checkedAt 本次聚合时间
 * @param available RabbitMQ 管理接口是否可用
 */
public record QueueDepthResponse(List<QueueDepthItem> queues, Instant checkedAt,
                                 boolean available) {
}