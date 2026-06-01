package com.barezen.saas.common.messaging;

import com.barezen.saas.contracts.event.EventEnvelope;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/**
 * 等待 broker 确认的事件发布。
 *
 * <p>Outbox 只有在 publisher confirm 返回 ack 后才能标记已发布；
 * 超时、nack 或连接异常都视为失败，交给调用方退避重试。</p>
 */
public final class ConfirmedEventPublisher {

    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    public static void publish(RabbitTemplate rabbitTemplate, EventEnvelope envelope) {
        CorrelationData correlation = new CorrelationData(envelope.eventId().toString());
        rabbitTemplate.convertAndSend(TopologyNames.EVENTS_EXCHANGE, envelope.eventType(),
                EventMessages.toMessage(envelope), correlation);
        awaitDelivered(correlation);
    }

    /**
     * 等待确认并检查退回：不可路由的消息 broker 仍会 ack，但会挂 returned，
     * 必须视为投递失败，避免 Outbox 标记已发布后静默丢失。
     */
    static void awaitDelivered(CorrelationData correlation) {
        try {
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (confirm == null || !confirm.isAck()) {
                throw new IllegalStateException("broker 未确认事件");
            }
            if (correlation.getReturned() != null) {
                throw new IllegalStateException("事件不可路由，broker 已退回");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待事件确认被中断", exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new IllegalStateException("等待事件确认失败", exception);
        }
    }

    private ConfirmedEventPublisher() {
    }
}
