package com.barezen.saas.common.messaging.consumer;

import com.barezen.saas.contracts.event.EventEnvelope;

/**
 * 消费幂等预留接口。
 *
 * <p>业务阶段由各消费服务在自己的数据库实现：重复 event_id 直接放行并 ACK，
 * 不重复执行业务副作用。当前未建 inbox_events 表，消费端以业务唯一键幂等。</p>
 */
public interface InboxGuard {

    /**
     * 判断事件是否已处理。
     *
     * @param envelope 待处理事件
     * @return true 表示已处理过，消费者应直接 ACK
     */
    boolean alreadyProcessed(EventEnvelope envelope);
}
