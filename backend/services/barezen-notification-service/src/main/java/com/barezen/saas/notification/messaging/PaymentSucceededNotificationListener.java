package com.barezen.saas.notification.messaging;

import com.barezen.saas.common.messaging.consumer.ManualAckEventConsumer;
import com.barezen.saas.contracts.event.EventTypes;
import com.barezen.saas.notification.service.PaymentReceiptService;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * 支付成功通知消费者。
 *
 * <p>手动确认，处理失败按退避重试，超限或格式错误进入死信队列。</p>
 */
@Component
@ConditionalOnProperty(name = "barezen.notification.events-enabled",
        havingValue = "true", matchIfMissing = true)
public class PaymentSucceededNotificationListener {

    public static final String EVENT_TYPE = EventTypes.PAYMENT_INTENT_SUCCEEDED;

    private final PaymentReceiptService paymentReceiptService;

    public PaymentSucceededNotificationListener(PaymentReceiptService paymentReceiptService) {
        this.paymentReceiptService = paymentReceiptService;
    }

    @RabbitListener(queues = "#{@paymentSucceededQueue.name}")
    public void onMessage(Message message, Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag)
            throws IOException {
        ManualAckEventConsumer.consume(message, channel, deliveryTag,
                "支付成功通知", paymentReceiptService::handle);
    }
}