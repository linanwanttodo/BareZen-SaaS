package com.barezen.saas.entitlement.messaging;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅事件顺序控制：只接受比已记录时间更新的事件，迟到的旧事件直接丢弃。
 *
 * <p>顺序判定、游标推进与业务处理必须处于同一事务：业务失败时游标一起回滚，
 * 消息重试仍会被接受；只有业务成功提交后游标才向前推进。</p>
 */
@Service
public class SubscriptionEventOrdering {

    private final SubscriptionEventCursorRepository cursorRepository;

    public SubscriptionEventOrdering(SubscriptionEventCursorRepository cursorRepository) {
        this.cursorRepository = cursorRepository;
    }

    /**
     * 在同一事务内完成顺序判定并执行业务处理；过期或重复事件返回 false 且不执行业务。
     * 缺少时间戳的旧版事件保持兼容，直接执行业务且不记游标。
     */
    @Transactional
    public boolean acceptAndRun(UUID subscriptionId, Instant updatedAt, Runnable action) {
        if (!accept(subscriptionId, updatedAt)) {
            return false;
        }
        action.run();
        return true;
    }

    /**
     * 业务幂等冲突已确认该事件被处理过时补记游标，独立事务提交。
     */
    @Transactional
    public void markProcessed(UUID subscriptionId, Instant updatedAt) {
        if (subscriptionId == null || updatedAt == null) {
            return;
        }
        Optional<SubscriptionEventCursor> cursor =
                cursorRepository.findByIdForUpdate(subscriptionId);
        if (cursor.isEmpty()) {
            SubscriptionEventCursor created = new SubscriptionEventCursor();
            created.setSubscriptionId(subscriptionId);
            created.setUpdatedAt(updatedAt);
            cursorRepository.saveAndFlush(created);
            return;
        }
        if (updatedAt.isAfter(cursor.get().getUpdatedAt())) {
            cursor.get().setUpdatedAt(updatedAt);
            cursorRepository.saveAndFlush(cursor.get());
        }
    }

    private boolean accept(UUID subscriptionId, Instant updatedAt) {
        if (subscriptionId == null || updatedAt == null) {
            return true;
        }
        Optional<SubscriptionEventCursor> cursor =
                cursorRepository.findByIdForUpdate(subscriptionId);
        if (cursor.isEmpty()) {
            SubscriptionEventCursor created = new SubscriptionEventCursor();
            created.setSubscriptionId(subscriptionId);
            created.setUpdatedAt(updatedAt);
            cursorRepository.saveAndFlush(created);
            return true;
        }
        if (!updatedAt.isAfter(cursor.get().getUpdatedAt())) {
            return false;
        }
        cursor.get().setUpdatedAt(updatedAt);
        cursorRepository.saveAndFlush(cursor.get());
        return true;
    }
}
