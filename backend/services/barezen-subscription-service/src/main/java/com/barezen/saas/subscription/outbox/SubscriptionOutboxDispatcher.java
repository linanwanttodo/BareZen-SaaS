package com.barezen.saas.subscription.outbox;

import com.barezen.saas.common.messaging.ConfirmedEventPublisher;
import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 订阅 Outbox 调度器。
 *
 * <p>成功标记发布时间；失败按指数退避，最长 60 秒，超过 10 次保留现场。
 * 每条事件先原子认领再投递，多实例部署时不会重复发布；实例崩溃留下的
 * 认领在超时后被重新接管。</p>
 */
@Component
public class SubscriptionOutboxDispatcher {

    private static final int MAX_ATTEMPTS = 10;
    private static final int BATCH_SIZE = 50;
    private static final Duration CLAIM_TIMEOUT = Duration.ofMinutes(2);
    private static final Logger log = LoggerFactory.getLogger(SubscriptionOutboxDispatcher.class);

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;

    public SubscriptionOutboxDispatcher(OutboxEventRepository outboxEventRepository,
                                        RabbitTemplate rabbitTemplate) {
        this.outboxEventRepository = outboxEventRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Scheduled(fixedDelayString = "${barezen.subscription.outbox-interval-ms:2000}",
            initialDelayString = "${barezen.subscription.outbox-initial-delay-ms:5000}")
    public void dispatchDueEvents() {
        Instant now = Instant.now();
        Instant staleBefore = now.minus(CLAIM_TIMEOUT);
        List<OutboxEventEntity> due = outboxEventRepository
                .findDue(now, staleBefore, PageRequest.of(0, BATCH_SIZE));
        for (OutboxEventEntity event : due) {
            if (outboxEventRepository.claim(event.getId(), now, staleBefore) == 0) {
                // 已被其他实例认领，本轮跳过
                continue;
            }
            try {
                EventEnvelope envelope = EnvelopeCodec.decode(
                        event.getPayload().getBytes(StandardCharsets.UTF_8));
                ConfirmedEventPublisher.publish(rabbitTemplate, envelope);
                outboxEventRepository.markPublished(event.getId(), Instant.now());
            } catch (RuntimeException exception) {
                int attempts = event.getAttempts() + 1;
                Instant nextAttemptAt;
                if (attempts >= MAX_ATTEMPTS) {
                    // 超过上限后停止重扫，保留记录等待人工重置
                    nextAttemptAt = Instant.now().plus(Duration.ofDays(365));
                    log.error("订阅事件多次投递失败，保留待人工处理: eventId={}",
                            event.getEventId(), exception);
                } else {
                    long backoff = Math.min(60, 1L << Math.min(attempts, 6));
                    nextAttemptAt = Instant.now().plusSeconds(backoff);
                    log.warn("订阅事件投递失败，将在 {} 秒后重试: eventId={}", backoff,
                            event.getEventId());
                }
                outboxEventRepository.reschedule(event.getId(), attempts, nextAttemptAt);
            }
        }
    }
}
