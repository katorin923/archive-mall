package com.lwyatt.backend.controller;

import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

@RestController
@RequestMapping("/api/console/orders")
@PreAuthorize("hasRole('admin')")
public class OrderAuditController {
    public record Metrics(long oldestUnsentSeconds, long expiredPendingOrders, long overdueClosingOrders, Long failedQueueMessages) {}
    public record Allocation(String orderNo, String status, long quantity, long expectedLocked, long flowLocked) {}
    public record Difference(String productId, long locked, long expected, List<Allocation> orders) {}

    private final JdbcTemplate db;
    private final AmqpAdmin broker;

    public OrderAuditController(JdbcTemplate db, AmqpAdmin broker) {
        this.db = db;
        this.broker = broker;
    }

    @GetMapping("/monitor")
    public Metrics monitor() {
        Long failed = null;
        try {
            var info = broker.getQueueInfo("order.timeout.failed");
            if (info != null) failed = info.getMessageCount();
        } catch (AmqpException unavailable) {
            // Return database metrics even during a broker outage. Null means queue depth is unknown.
        }
        var queueDepth = failed;
        return db.queryForObject("""
                SELECT COALESCE((SELECT TIMESTAMPDIFF(SECOND, MIN(created_at), CURRENT_TIMESTAMP(6))
                                 FROM mall_outbox WHERE status='PENDING'), 0),
                       (SELECT COUNT(*) FROM mall_order WHERE status='PENDING_PAYMENT' AND expires_at<=CURRENT_TIMESTAMP(6)),
                       (SELECT COUNT(*) FROM mall_order WHERE status='CLOSING'
                        AND closing_started_at<=CURRENT_TIMESTAMP(6)-INTERVAL 5 MINUTE)
                """, (rs, i) -> new Metrics(rs.getLong(1), rs.getLong(2), rs.getLong(3), queueDepth));
    }

    @GetMapping("/reconciliation")
    public List<Difference> reconciliation() {
        return db.query("""
                WITH flows AS (
                  SELECT product_id, business_no AS order_no,
                         SUM(CASE WHEN action='LOCK' THEN quantity ELSE -quantity END) AS flow_qty
                  FROM mall_stock_flow WHERE action IN ('LOCK','RELEASE','SHIP') GROUP BY product_id,business_no
                ), refs AS (
                  SELECT product_id, order_no FROM mall_order_item UNION SELECT product_id,order_no FROM flows
                ), allocations AS (
                  SELECT r.product_id, r.order_no, o.status, COALESCE(i.quantity,0) AS quantity,
                         CASE WHEN (o.status IN ('PENDING_PAYMENT','CLOSING','PENDING_SHIPMENT')
                                    OR (o.status='REFUNDING' AND refund.release_locked))
                                   AND o.tracking_no IS NULL THEN COALESCE(i.quantity,0) ELSE 0 END AS expected_qty,
                         COALESCE(f.flow_qty,0) AS flow_qty
                  FROM refs r LEFT JOIN mall_order_item i ON i.order_no=r.order_no AND i.product_id=r.product_id
                  LEFT JOIN mall_order o ON o.order_no=r.order_no
                  LEFT JOIN mall_payment p ON p.order_no=o.order_no
                  LEFT JOIN mall_refund refund ON refund.merchant_no=p.merchant_no
                  LEFT JOIN flows f ON f.product_id=r.product_id AND f.order_no=r.order_no
                ), totals AS (
                  SELECT product_id, SUM(expected_qty) AS expected, SUM(expected_qty<>flow_qty) AS mismatches
                  FROM allocations GROUP BY product_id
                )
                SELECT s.product_id,s.locked,COALESCE(t.expected,0),a.order_no,a.status,a.quantity,a.expected_qty,a.flow_qty
                FROM mall_sku s LEFT JOIN totals t ON t.product_id=s.product_id
                LEFT JOIN allocations a ON a.product_id=s.product_id
                WHERE s.locked<>COALESCE(t.expected,0) OR COALESCE(t.mismatches,0)>0
                ORDER BY s.product_id,a.order_no
                """, (ResultSetExtractor<List<Difference>>) rs -> {
            var differences = new LinkedHashMap<String, Difference>();
            while (rs.next()) {
                String productId = rs.getString(1);
                var difference = differences.get(productId);
                if (difference == null) {
                    difference = new Difference(productId, rs.getLong(2), rs.getLong(3), new ArrayList<>());
                    differences.put(productId, difference);
                }
                if (rs.getString(4) != null) {
                    difference.orders().add(new Allocation(rs.getString(4), rs.getString(5), rs.getLong(6), rs.getLong(7), rs.getLong(8)));
                }
            }
            return List.copyOf(differences.values());
        });
    }
}
