package com.barezen.saas.usage.event;

/**
 * 用量聚合投影：数量合计与事件条数。
 */
public interface UsageAggregate {

    long getTotal();

    long getEventCount();
}