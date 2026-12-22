package com.lwyatt.backend.messaging;

import com.lwyatt.backend.service.OrderLifecycle;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

@Component
public class TimeoutConsumer {
    private static final Logger log = LoggerFactory.getLogger(TimeoutConsumer.class);
    private final ObjectMapper json;
    private final OrderLifecycle orders;

    public TimeoutConsumer(ObjectMapper json, OrderLifecycle orders) {
        this.json = json;
        this.orders = orders;
    }

    @RabbitListener(queues = OrderTimeoutQueues.CHECK, ackMode = "MANUAL")
    public void receive(Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        TimeoutPublisher.Reminder event;
        try {
            event = json.readValue(message.getBody(), TimeoutPublisher.Reminder.class);
            if (event.eventId() == null || event.eventId().isBlank() || event.orderNo() == null ||
                    event.orderNo().isBlank() || event.expiresAt() == null) throw new IllegalArgumentException("Missing timeout fields");
        } catch (RuntimeException ex) {
            log.warn("Malformed order timeout reminder", ex);
            channel.basicReject(tag, false);
            return;
        }
        try {
            orders.checkTimeout(event.orderNo());
        } catch (RuntimeException ex) {
            log.warn("Order timeout check failed for {} ({})", event.orderNo(), event.eventId(), ex);
            // Quorum delivery count bounds rejected redeliveries. Its DLX retains exhausted messages.
            channel.basicReject(tag, true);
            return;
        }
        channel.basicAck(tag, false);
        log.info("Processed order timeout check for {} ({})", event.orderNo(), event.eventId());
    }
}
