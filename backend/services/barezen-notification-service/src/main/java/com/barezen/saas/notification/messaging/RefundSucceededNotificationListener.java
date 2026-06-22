package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.consumer.ManualAckEventConsumer;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.notification.service.RefundReceiptService;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * 退款成功通知消费者。
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class RefundSucceededNotificationListener {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_REFUND_SUCCEEDED;

    private final RefundReceiptService refundReceiptService;

    public RefundSucceededNotificationListener(RefundReceiptService refundReceiptService) {
        this.refundReceiptService = refundReceiptService;
    }

    @RabbitListener(queues = "#{@refundSucceededQueue.name}")
    public void onMessage(Message message, Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag)
            throws IOException {
        ManualAckEventConsumer.consume(message, channel, deliveryTag,
                "退款成功通知", refundReceiptService::handle);
    }
}
