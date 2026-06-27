package com.barezen.saas.common.messaging.consumer;

import com.barezen.saas.common.messaging.EnvelopeCodec;
import com.barezen.saas.contracts.event.EventContractException;
import com.barezen.saas.contracts.event.EventEnvelope;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;

/**
 * 手动确认的事件消费。
 *
 * <p>正常处理成功后确认；处理异常按 {@link RetryPolicy} 在当前投递内退避重试，
 * 超过最大次数拒绝并进入死信队列；事件格式错误立即拒绝，不占用重试次数。</p>
 */
public final class ManualAckEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ManualAckEventConsumer.class);

    /**
     * 事件处理逻辑。允许抛出运行时异常触发重试。
     */
    @FunctionalInterface
    public interface EventHandler {
        void handle(EventEnvelope envelope);
    }

    public static void consume(Message message, Channel channel, long deliveryTag,
                               String label, EventHandler handler) throws IOException {
        consume(message, channel, deliveryTag, label, handler, RetryPolicy::backoffMillis);
    }

    /**
     * 与 {@link #consume(Message, Channel, long, String, EventHandler)} 相同，
     * 但退避时长由调用方提供。默认实现按 {@link RetryPolicy} 指数退避。
     *
     * <p>退避时长返回负值表示已无可重试次数，应立即拒绝进死信队列。</p>
     */
    public static void consume(Message message, Channel channel, long deliveryTag,
                               String label, EventHandler handler, Backoff backoff)
            throws IOException {
        EventEnvelope envelope;
        try {
            envelope = EnvelopeCodec.decode(message.getBody());
        } catch (EventContractException exception) {
            log.error("{} 事件无法解析，转入死信队列", label, exception);
            channel.basicReject(deliveryTag, false);
            return;
        }
        for (int attempt = 1; attempt <= RetryPolicy.MAX_DELIVERIES; attempt++) {
            try {
                handler.handle(envelope);
                channel.basicAck(deliveryTag, false);
                return;
            } catch (RuntimeException exception) {
                long waitMillis = backoff.waitMillis(attempt);
                if (waitMillis < 0) {
                    log.error("{} 处理失败且超过重试次数，转入死信队列: eventId={}",
                            label, envelope.eventId(), exception);
                    channel.basicReject(deliveryTag, false);
                    return;
                }
                log.warn("{} 处理失败，{} 毫秒后重试: eventId={}",
                        label, waitMillis, envelope.eventId(), exception);
                try {
                    sleepMillis(waitMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    channel.basicNack(deliveryTag, false, true);
                    return;
                }
            }
        }
    }

    /**
     * 单次退避等待。独立方法便于在测试中替换为无延迟策略。
     */
    static void sleepMillis(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    /**
     * 退避策略。
     */
    @FunctionalInterface
    public interface Backoff {
        long waitMillis(int deliveryAttempt);
    }

    private ManualAckEventConsumer() {
    }
}
