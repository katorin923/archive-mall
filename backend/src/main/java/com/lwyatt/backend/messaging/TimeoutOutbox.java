package com.lwyatt.backend.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class TimeoutOutbox {
    private static final Logger log = LoggerFactory.getLogger(TimeoutOutbox.class);
    private final JdbcTemplate db;
    private final TimeoutPublisher publisher;

    public TimeoutOutbox(JdbcTemplate db, TimeoutPublisher publisher) {
        this.db = db;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${mall.orders.outbox-poll:PT1S}")
    public void publishDue() {
        var due = db.query("""
                SELECT event_id, order_no, expires_at FROM mall_outbox
                WHERE status='PENDING' AND next_retry_at <= CURRENT_TIMESTAMP(6)
                ORDER BY next_retry_at, event_id LIMIT 32
                """, (rs, i) -> new TimeoutPublisher.Reminder(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()));
        for (var event : due) {
            String claim = UUID.randomUUID().toString();
            int won = db.update("""
                    UPDATE mall_outbox SET claim_token=?, attempts=attempts+1,
                    next_retry_at=DATE_ADD(CURRENT_TIMESTAMP(6), INTERVAL 30 SECOND)
                    WHERE event_id=? AND status='PENDING' AND next_retry_at <= CURRENT_TIMESTAMP(6)
                    """, claim, event.eventId());
            if (won == 0) continue;
            try {
                publisher.send(event);
            } catch (Exception ex) {
                db.update("""
                        UPDATE mall_outbox SET claim_token=NULL, last_error=?,
                        next_retry_at=TIMESTAMPADD(SECOND, LEAST(300, POW(2, LEAST(attempts, 9))), CURRENT_TIMESTAMP(6))
                        WHERE event_id=? AND claim_token=?
                        """, ex.getClass().getSimpleName(), event.eventId(), claim);
                log.warn("Order timeout publish failed for {} ({})", event.orderNo(), event.eventId(), ex);
                if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                return;
            }
            db.update("""
                    UPDATE mall_outbox SET status='SENT', sent_at=CURRENT_TIMESTAMP(6), claim_token=NULL, last_error=NULL
                    WHERE event_id=? AND claim_token=?
                    """, event.eventId(), claim);
        }
    }
}
