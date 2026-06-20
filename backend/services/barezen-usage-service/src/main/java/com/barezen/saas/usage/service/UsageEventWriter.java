package com.barezen.saas.usage.service;

import com.barezen.saas.usage.event.UsageEventEntity;
import com.barezen.saas.usage.event.UsageEventRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用量事件写入器：以独立短事务落库。
 *
 * <p>并发同键上报时，唯一约束冲突只回滚本写入事务，调用方随后可在新事务中回查已有事件，
 * 避免冲突异常污染外层事务。</p>
 */
@Component
public class UsageEventWriter {

    private final UsageEventRepository usageEventRepository;

    public UsageEventWriter(UsageEventRepository usageEventRepository) {
        this.usageEventRepository = usageEventRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public UsageEventEntity insert(UsageEventEntity event) {
        usageEventRepository.saveAndFlush(event);
        return event;
    }
}
