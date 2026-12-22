package com.lwyatt.backend.order;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

@Service
public class OrderQueries {
    private final JdbcTemplate db;
    public OrderQueries(JdbcTemplate db) { this.db = db; }

    public record Summary(String orderNo, String status, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal total, Instant createdAt, Instant expiresAt) {}
    public record Item(String productId, String name, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal unitPrice, int quantity) {}
    public record Flow(String productId, String action, long quantity, Instant createdAt) {}
    public record Address(String recipient, String phone, String region, String detail) {}
    public record Payment(String merchantNo, String channel, String channelNo, String currency) {}
    public record Refund(String refundNo, String status, String reason, String channelRefundNo,
                         @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal amount) {}
    public record Detail(Summary order, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal freight, Address address, String carrier, String trackingNo,
                         String paymentStatus, Payment payment, Refund refund, List<Item> items, List<Flow> stockFlows, Instant serverTime) {}

    private Summary summary(ResultSet rs) throws SQLException {
        return new Summary(rs.getString("order_no"), rs.getString("status"), rs.getBigDecimal("total_amount"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("expires_at").toInstant());
    }

    List<Summary> list(String owner, String status, int page) {
        StringBuilder sql = new StringBuilder("SELECT o.* FROM mall_order o JOIN mall_account a ON a.id=o.account_id WHERE 1=1");
        var args = new ArrayList<Object>();
        if (owner != null) { sql.append(" AND a.username=?"); args.add(owner); }
        if (status != null && !status.isBlank()) { sql.append(" AND o.status=?"); args.add(status); }
        sql.append(" ORDER BY o.created_at DESC,o.order_no LIMIT 20 OFFSET ?");
        args.add(((long) page - 1) * 20);
        return db.query(sql.toString(), (rs,i) -> summary(rs), args.toArray());
    }

    @Transactional(readOnly=true)
    public Detail detail(String owner, String orderNo) {
        var args = owner == null ? new Object[]{orderNo} : new Object[]{orderNo, owner};
        var orders = db.query("""
                SELECT o.*,p.status AS payment_status,p.merchant_no,p.channel,p.channel_no,p.currency,
                       r.refund_no,r.status AS refund_status,r.reason,r.amount AS refund_amount,r.channel_refund_no,
                       CURRENT_TIMESTAMP(6) AS server_time FROM mall_order o
                JOIN mall_account a ON a.id=o.account_id LEFT JOIN mall_payment p ON p.order_no=o.order_no
                LEFT JOIN mall_refund r ON r.merchant_no=p.merchant_no WHERE o.order_no=?
                """ + (owner == null ? "" : " AND a.username=?"), (rs,i) -> new Detail(summary(rs),
                rs.getBigDecimal("freight"), new Address(rs.getString("recipient"),rs.getString("phone"),
                rs.getString("region"),rs.getString("detail")), rs.getString("carrier"),rs.getString("tracking_no"),
                rs.getString("payment_status"),
                rs.getString("merchant_no") == null ? null : new Payment(rs.getString("merchant_no"),rs.getString("channel"),
                        rs.getString("channel_no"),rs.getString("currency")),
                rs.getString("refund_no") == null ? null : new Refund(rs.getString("refund_no"),rs.getString("refund_status"),
                        rs.getString("reason"),rs.getString("channel_refund_no"),rs.getBigDecimal("refund_amount")),
                List.of(), List.of(),rs.getTimestamp("server_time").toInstant()), args);
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "订单不存在");
        var head = orders.getFirst();
        var items = db.query("SELECT product_id,product_name,unit_price,quantity FROM mall_order_item WHERE order_no=? ORDER BY product_id",
                (rs,i) -> new Item(rs.getString(1),rs.getString(2),rs.getBigDecimal(3),rs.getInt(4)), orderNo);
        List<Flow> flows = owner == null ? db.query("""
                SELECT product_id,action,quantity,created_at FROM mall_stock_flow
                WHERE business_no=? AND action IN ('LOCK','SHIP','RELEASE','RETURN') ORDER BY id
                """, (rs,i) -> new Flow(rs.getString(1),rs.getString(2),rs.getLong(3),rs.getTimestamp(4).toInstant()), orderNo) : List.of();
        return new Detail(head.order(),head.freight(),head.address(),head.carrier(),head.trackingNo(),head.paymentStatus(),
                head.payment(),head.refund(),items,flows,head.serverTime());
    }
}
