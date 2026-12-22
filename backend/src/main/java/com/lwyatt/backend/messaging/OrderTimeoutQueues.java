package com.lwyatt.backend.messaging;

import org.springframework.amqp.core.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class OrderTimeoutQueues {
    static final String EXCHANGE = "order.timeout";
    static final String WAIT = "order.timeout.wait";
    static final String CHECK = "order.timeout.check";
    static final String FAILED = "order.timeout.failed";

    @Bean
    public Declarables timeoutTopology() {
        var exchange = new DirectExchange(EXCHANGE, true, false);
        var wait = forwarded(WAIT, CHECK).build();
        var check = forwarded(CHECK, FAILED).deliveryLimit(3).build();
        var failed = QueueBuilder.durable(FAILED).quorum().build();
        return new Declarables(exchange, wait, check, failed,
                BindingBuilder.bind(wait).to(exchange).with(WAIT),
                BindingBuilder.bind(check).to(exchange).with(CHECK),
                BindingBuilder.bind(failed).to(exchange).with(FAILED));
    }

    private QueueBuilder forwarded(String name, String destination) {
        return QueueBuilder.durable(name).quorum().overflow(QueueBuilder.Overflow.rejectPublish)
                .deadLetterExchange(EXCHANGE).deadLetterRoutingKey(destination)
                .withArgument("x-dead-letter-strategy", "at-least-once");
    }
}
