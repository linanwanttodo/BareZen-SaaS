package com.barezen.saas.entitlement.messaging;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅事件顺序控制：只接受比已记录时间更新的事件，迟到的旧事件直接丢弃。
 */
@Service
public class SubscriptionEventOrdering {

    private final SubscriptionEventCursorRepository cursorRepository;

    public SubscriptionEventOrdering(SubscriptionEventCursorRepository cursorRepository) {
        this.cursorRepository = cursorRepository;
    }

    /**
     * 是否接受该事件；缺少时间戳的旧版事件保持兼容，直接接受。
     */
    @Transactional
    public boolean accept(UUID subscriptionId, Instant updatedAt) {
        if (subscriptionId == null || updatedAt == null) {
            return true;
        }
        Optional<SubscriptionEventCursor> cursor = cursorRepository.findById(subscriptionId);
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
