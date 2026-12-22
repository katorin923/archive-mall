package com.lwyatt.backend.messaging;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Component
public class TimeoutPublisher {
    public record Reminder(String eventId, String orderNo, Instant expiresAt) {}

    private final RabbitTemplate rabbit;
    private final ObjectMapper json;

    public TimeoutPublisher(RabbitTemplate rabbit, ObjectMapper json) {
        this.rabbit = rabbit;
        this.json = json;
    }

    public void send(Reminder event) throws Exception {
        var properties = new MessageProperties();
        properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setMessageId(event.eventId());
        // Each attempt needs its own correlation id. The business event id stays stable on redelivery.
        var receipt = new CorrelationData();
        var message = new Message(json.writeValueAsBytes(event), properties);
        rabbit.execute(channel -> {
            // Connecting and redeclaring topology can take time after an outage.
            var remaining = Duration.between(Instant.now(), event.expiresAt());
            String route = OrderTimeoutQueues.CHECK;
            if (remaining.isPositive()) {
                route = OrderTimeoutQueues.WAIT;
                properties.setExpiration(Long.toString(remaining.plusNanos(999_999).toMillis()));
            }
            rabbit.doSend(channel, OrderTimeoutQueues.EXCHANGE, route, message, true, receipt);
            return null;
        });
        var confirm = receipt.getFuture().get(5, TimeUnit.SECONDS);
        if (!confirm.ack() || receipt.getReturned() != null) {
            throw new IllegalStateException(receipt.getReturned() != null ? "Unroutable timeout reminder" : "Broker rejected reminder");
        }
    }
}
