package com.barezen.saas.contracts.api.platform;

/**
 * 单个消息队列的堆积情况。
 *
 * @param queue      队列名
 * @param messages   待消费消息数
 * @param consumers  消费者数量，0 表示没有消费者在消费
 * @param deadLetter 是否为死信队列
 */
public record QueueDepthItem(String queue, long messages, int consumers, boolean deadLetter) {
}