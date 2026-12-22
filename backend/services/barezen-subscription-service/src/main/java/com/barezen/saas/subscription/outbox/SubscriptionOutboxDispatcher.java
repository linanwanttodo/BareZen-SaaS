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
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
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
    /** 超过重试上限后的最长退避：队列恢复后仍会继续投递，不再冻结一年。 */
    static final long MAX_BACKOFF_SECONDS = 1800L;
    private static final int BATCH_SIZE = 50;
    private static final Duration CLAIM_TIMEOUT = Duration.ofMinutes(2);
    private static final Logger log = LoggerFactory.getLogger(SubscriptionOutboxDispatcher.class);

    private final io.micrometer.core.instrument.Counter publishedCounter;
    private final io.micrometer.core.instrument.Counter failedCounter;

    private final OutboxEventRepository outboxEventRepository;
    private final RabbitTemplate rabbitTemplate;

    public SubscriptionOutboxDispatcher(OutboxEventRepository outboxEventRepository,
                                        RabbitTemplate rabbitTemplate,
                                     MeterRegistry meterRegistry) {
        this.publishedCounter = meterRegistry.counter("barezen.outbox.published", "service", "subscription");
        this.failedCounter = meterRegistry.counter("barezen.outbox.failed", "service", "subscription");
        Gauge.builder("barezen.outbox.pending", outboxEventRepository,
                        OutboxEventRepository::countByPublishedAtIsNull)
                .description("未发布 Outbox 事件数")
                .tag("service", "subscription")
                .register(meterRegistry);
        Gauge.builder("barezen.outbox.oldest_pending_age_seconds", outboxEventRepository,
                        repository -> {
                            Instant oldest = repository.findOldestPendingCreatedAt();
                            return oldest == null ? 0.0 : Math.max(0,
                                    Duration.between(oldest, Instant.now()).toSeconds());
                        })
                .description("最老未发布 Outbox 事件的等待秒数")
                .tag("service", "subscription")
                .register(meterRegistry);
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
                publishedCounter.increment();
            } catch (RuntimeException exception) {
                failedCounter.increment();
                int attempts = event.getAttempts() + 1;
                long backoff;
                if (attempts >= MAX_ATTEMPTS) {
                    // 超过上限后按最长间隔继续重试：队列恢复后事件仍会送达，
                    // 不再用一年后的时间戳静默冻结
                    backoff = MAX_BACKOFF_SECONDS;
                    log.error("订阅事件投递失败已达 {} 次，按最长间隔 {} 秒继续重试: "
                                    + "eventId={}",
                            attempts, backoff, event.getEventId(), exception);
                } else {
                    backoff = Math.min(60, 1L << Math.min(attempts, 6));
                    log.warn("订阅事件投递失败，将在 {} 秒后重试: eventId={}", backoff,
                            event.getEventId());
                }
                outboxEventRepository.reschedule(event.getId(), attempts,
                        Instant.now().plusSeconds(backoff));
            }
        }
    }
}
