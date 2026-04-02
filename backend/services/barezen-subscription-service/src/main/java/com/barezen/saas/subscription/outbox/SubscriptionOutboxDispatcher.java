package com.barezen.saas.subscription.outbox;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.common.messaging.EventMessages;
import com.barezen.saas.common.messaging.TopologyNames;
import com.barezen.saas.contracts.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅 Outbox 调度器。
 *
 * <p>成功标记发布时间；失败按指数退避，最长 60 秒，超过 10 次保留现场。</p>
 */
@Component
public class SubscriptionOutboxDispatcher {

    private static final int MAX_ATTEMPTS = 10;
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
    @Transactional
    public void dispatchDueEvents() {
        List<OutboxEventEntity> due = outboxEventRepository
                .findTop50ByPublishedAtIsNullAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                        Instant.now());
        for (OutboxEventEntity event : due) {
            try {
                EventEnvelope envelope = EnvelopeCodec.decode(
                        event.getPayload().getBytes(StandardCharsets.UTF_8));
                rabbitTemplate.convertAndSend(TopologyNames.EVENTS_EXCHANGE,
                        envelope.eventType(), EventMessages.toMessage(envelope));
                event.setPublishedAt(Instant.now());
            } catch (RuntimeException exception) {
                int attempts = event.getAttempts() + 1;
                event.setAttempts(attempts);
                if (attempts >= MAX_ATTEMPTS) {
                    log.error("订阅事件多次投递失败，保留待人工处理: eventId={}",
                            event.getEventId(), exception);
                } else {
                    long backoff = Math.min(60, 1L << Math.min(attempts, 6));
                    event.setNextAttemptAt(Instant.now().plusSeconds(backoff));
                    log.warn("订阅事件投递失败，将在 {} 秒后重试: eventId={}", backoff,
                            event.getEventId());
                }
            }
            outboxEventRepository.save(event);
        }
    }
}
