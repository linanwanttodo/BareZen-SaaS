package com.barezen.saas.usage.web;

/**
 * 用量聚合视图：数量合计与事件条数。
 */
public record UsageAggregateView(long total, long eventCount) {
}