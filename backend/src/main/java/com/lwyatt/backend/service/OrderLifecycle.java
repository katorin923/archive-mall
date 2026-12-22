package com.lwyatt.backend.service;

import com.lwyatt.backend.service.PaymentChannel.Intent;
import com.lwyatt.backend.service.PaymentChannel.Receipt;
import com.lwyatt.backend.service.PaymentChannel.State;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class OrderLifecycle {
    private static final Logger log = LoggerFactory.getLogger(OrderLifecycle.class);
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final List<PaymentChannel> channels;

    public OrderLifecycle(JdbcTemplate db, TransactionTemplate tx, List<PaymentChannel> channels) {
        this.db = db;
        this.tx = tx;
        this.channels = List.copyOf(channels);
    }

    public record Status(String status) {}
    public record Cashier(String status, String merchantNo, String checkoutUrl, String channel) {}
    private record Order(String no, long owner, String status, Instant expiresAt, BigDecimal amount) {}
    private record Payment(String channel, Intent intent, String status, String channelNo, Instant paidAt) {}
    private record Item(String product, int quantity) {}
    private record Refund(String no, String status, boolean release) {}

    public Cashier pay(long buyer, String orderNo) {
        var payment = tx.execute(t -> {
            var order = locked(orderNo, buyer);
            if (!order.status().equals("PENDING_PAYMENT") || !now().isBefore(order.expiresAt())) {
                throw conflict("订单已不能付款");
            }
            var existing = payment(order);
            if (existing != null) return existing;
            if (channels.size() != 1) throw unavailable();
            String merchant = UUID.randomUUID().toString();
            db.update("""
                    INSERT INTO mall_payment(merchant_no, order_no, channel, amount, currency, status)
                    VALUES(?,?,?,?,'CNY','REQUESTED')
                    """, merchant, orderNo, channels.getFirst().name(), order.amount());
            return payment(order);
        });
        var channel = channel(payment);
        var checkout = channel.start(payment.intent());
        return new Cashier(status(orderNo).status(), payment.intent().merchantNo(), checkout.checkoutUrl(), channel.name());
    }

    public Status refresh(long buyer, String orderNo) {
        var order = tx.execute(t -> locked(orderNo, buyer));
        switch (order.status()) {
            case "PENDING_PAYMENT" -> {
                if (!now().isBefore(order.expiresAt())) checkTimeout(orderNo);
                else {
                    var p = payment(order);
                    if (p != null) {
                        Receipt receipt = query(p);
                        if (receipt != null) settle(p, receipt);
                    }
                }
            }
            case "CLOSING" -> checkTimeout(orderNo);
            case "REFUNDING" -> runRefund(orderNo);
            default -> { }
        }
        return status(orderNo);
    }

    /** Used only by the development cashier. The channel ledger still controls amount and deadline. */
    public Status testPay(long buyer, String orderNo, TestPaymentChannel cashier) {
        var order = tx.execute(t -> locked(orderNo, buyer));
        var p = payment(order);
        if (p == null || !p.channel().equals(cashier.name())) throw conflict("请先发起测试支付");
        cashier.capture(p.intent().merchantNo());
        return refresh(buyer, orderNo);
    }

    public void callback(Receipt notification, String signature) {
        if (channels.size() != 1) throw unavailable();
        var gateway = channels.getFirst();
        var receipt = gateway.verifyNotification(notification, signature);
        if (receipt == null || receipt.state() != State.PAID) throw conflict("无有效收款记录");
        var orderNo = orderForMerchant(receipt.merchantNo());
        var p = payment(readOrder(orderNo, false));
        if (!gateway.name().equals(p.channel())) throw conflict("支付渠道不匹配");
        settle(p, receipt);
    }

    public Status cancel(Long buyer, String orderNo) {
        close(orderNo, buyer, false);
        return status(orderNo);
    }

    public void checkTimeout(String orderNo) {
        close(orderNo, null, true);
    }

    /** Persist the decision to freeze the order before any channel request. */
    private void close(String orderNo, Long buyer, boolean timeout) {
        Payment closing = tx.execute(t -> {
            var order = locked(orderNo, buyer);
            switch (order.status()) {
                case "PENDING_PAYMENT", "CLOSING" -> {
                    if (timeout && order.status().equals("PENDING_PAYMENT") && now().isBefore(order.expiresAt())) {
                        int updated = db.update("""
                                UPDATE mall_outbox SET status='PENDING', expires_at=?, next_retry_at=CURRENT_TIMESTAMP(6),
                                claim_token=NULL, sent_at=NULL, last_error=NULL WHERE order_no=?
                                """, Timestamp.from(order.expiresAt()), orderNo);
                        if (updated != 1) throw new IllegalStateException("到期检查事件缺失 " + orderNo);
                        return null;
                    }
                    var p = payment(order);
                    if (p == null) {
                        inventory(orderNo, "RELEASE");
                        setStatus(orderNo, "CLOSED");
                        return null;
                    }
                    db.update("""
                            UPDATE mall_order SET status='CLOSING', next_retry_at=?,
                            closing_started_at=COALESCE(closing_started_at,CURRENT_TIMESTAMP(6)) WHERE order_no=?
                            """,
                            retryTime(), orderNo);
                    return p;
                }
                case "PENDING_SHIPMENT" -> {
                    if (!timeout) requestRefund(order, payment(order), "CANCEL_BEFORE_SHIPMENT", true);
                }
                case "PENDING_RECEIPT", "COMPLETED" -> {
                    if (!timeout) setStatus(orderNo, "AWAITING_RETURN");
                }
                default -> { }
            }
            return null;
        });
        if (closing != null) {
            Receipt result = query(closing);
            if (result != null && result.state() == State.OPEN) {
                validate(closing, result);
                try {
                    result = channel(closing).close(closing.intent());
                } catch (RuntimeException ex) {
                    log.warn("渠道关单结果未知，订单 {} 将重试", orderNo, ex);
                    return;
                }
            }
            if (result != null) settle(closing, result);
        } else if (!timeout && status(orderNo).status().equals("REFUNDING")) {
            runRefund(orderNo);
        }
    }

    private Receipt query(Payment p) {
        try {
            return channel(p).query(p.intent());
        } catch (RuntimeException ex) {
            log.warn("渠道暂未返回支付结果，商户单号 {}", p.intent().merchantNo(), ex);
            return null;
        }
    }

    /** Both asynchronous notification and authenticated channel lookup arrive here. */
    private void settle(Payment expected, Receipt receipt) {
        validate(expected, receipt);
        if (receipt.state() != State.PAID && receipt.state() != State.CLOSED) return;
        var orderNo = orderForMerchant(expected.intent().merchantNo());
        boolean refund = Boolean.TRUE.equals(tx.execute(t -> {
            var order = locked(orderNo, null);
            var p = payment(order);
            validate(p, receipt);
            if (p == null || order.amount().compareTo(p.intent().amount()) != 0) throw conflict("订单金额不匹配");
            if (p.status().equals("SUCCEEDED") || p.status().equals("LATE")) {
                if (receipt.state() == State.PAID && (!Objects.equals(p.channelNo(), receipt.channelNo())
                        || !p.paidAt().equals(micros(receipt.paidAt())))) throw conflict("渠道流水不匹配");
                return false;
            }
            boolean reserved = order.status().equals("PENDING_PAYMENT") || order.status().equals("CLOSING");
            if (receipt.state() == State.CLOSED) {
                if (reserved) {
                    inventory(orderNo, "RELEASE");
                    setStatus(orderNo, "CLOSED");
                }
                db.update("UPDATE mall_payment SET status='CLOSED' WHERE merchant_no=?", receipt.merchantNo());
                return false;
            }
            boolean confirmed = reserved && receipt.paidAt().isBefore(order.expiresAt());
            db.update("UPDATE mall_payment SET status=?, channel_no=?, paid_at=? WHERE merchant_no=?",
                    confirmed ? "SUCCEEDED" : "LATE", receipt.channelNo(), Timestamp.from(micros(receipt.paidAt())), receipt.merchantNo());
            if (confirmed) {
                setStatus(orderNo, "PENDING_SHIPMENT");
                return false;
            }
            requestRefund(order, p, reserved ? "LATE_PAYMENT" : "PAYMENT_AFTER_CLOSE", reserved);
            return true;
        }));
        if (refund) runRefund(orderNo);
    }

    private static void validate(Payment p, Receipt receipt) {
        if (p == null || receipt == null || receipt.state() == null
                || !p.intent().merchantNo().equals(receipt.merchantNo())
                || !p.intent().currency().equals(receipt.currency()) || receipt.amount() == null
                || p.intent().amount().compareTo(receipt.amount()) != 0) throw conflict("支付流水金额、币种或商户单号不匹配");
        if (receipt.state() == State.PAID && (receipt.channelNo() == null || receipt.channelNo().isBlank()
                || receipt.channelNo().length() > 128 || receipt.paidAt() == null)) throw conflict("缺少渠道收款凭据");
    }

    private void requestRefund(Order order, Payment p, String reason, boolean release) {
        db.update("""
                INSERT INTO mall_refund(refund_no,merchant_no,amount,currency,reason,release_locked,status,next_retry_at)
                VALUES(?,?,?,?,?,?,'REQUESTED',CURRENT_TIMESTAMP(6))
                """, UUID.randomUUID().toString(), p.intent().merchantNo(), p.intent().amount(), p.intent().currency(), reason, release);
        if (!order.status().equals("CLOSED")) setStatus(order.no(), "REFUNDING");
    }

    /** Claim a retry in a short transaction. Retried requests all use the same refund number. */
    private void runRefund(String orderNo) {
        record Work(Payment payment, Refund refund) {}
        var work = tx.execute(t -> {
            var p = payment(locked(orderNo, null));
            if (p == null) return null;
            var rows = db.query("SELECT refund_no,status,release_locked FROM mall_refund WHERE merchant_no=?",
                    (rs, row) -> new Refund(rs.getString(1), rs.getString(2), rs.getBoolean(3)), p.intent().merchantNo());
            if (rows.isEmpty() || rows.getFirst().status().equals("SUCCEEDED")) return null;
            var r = rows.getFirst();
            db.update("UPDATE mall_refund SET next_retry_at=? WHERE refund_no=?", retryTime(), r.no());
            return new Work(p, r);
        });
        if (work == null) return;
        PaymentChannel.Refunded receipt;
        var p = work.payment();
        var r = work.refund();
        try {
            receipt = channel(p).refund(r.no(), p.intent());
        } catch (RuntimeException ex) {
            log.warn("退款结果未知，退款单 {} 将重试", r.no(), ex);
            return;
        }
        if (receipt == null) return;
        if (!r.no().equals(receipt.refundNo()) || !p.intent().merchantNo().equals(receipt.merchantNo())
                || !p.intent().currency().equals(receipt.currency()) || receipt.amount() == null
                || p.intent().amount().compareTo(receipt.amount()) != 0 || receipt.channelRefundNo() == null
                || receipt.channelRefundNo().isBlank() || receipt.channelRefundNo().length() > 128) {
            throw conflict("退款回执不匹配");
        }
        tx.executeWithoutResult(t -> {
            var order = locked(orderNo, null);
            int changed = db.update("""
                    UPDATE mall_refund SET status='SUCCEEDED',channel_refund_no=?,next_retry_at=NULL
                    WHERE refund_no=? AND status='REQUESTED'
                    """, receipt.channelRefundNo(), r.no());
            if (changed == 0) return;
            if (r.release()) inventory(orderNo, "RELEASE");
            if (order.status().equals("REFUNDING")) setStatus(orderNo, "CLOSED");
        });
    }

    public Status ship(String orderNo, String carrier, String trackingNo) {
        return tx.execute(t -> {
            var order = locked(orderNo, null);
            if (!order.status().equals("PENDING_SHIPMENT")) throw conflict("仅待发货订单可发货");
            inventory(orderNo, "SHIP");
            db.update("UPDATE mall_order SET status='PENDING_RECEIPT', carrier=?, tracking_no=? WHERE order_no=?",
                    carrier, trackingNo, orderNo);
            return new Status("PENDING_RECEIPT");
        });
    }

    public Status receive(long buyer, String orderNo) {
        return tx.execute(t -> {
            var order = locked(orderNo, buyer);
            if (order.status().equals("PENDING_RECEIPT")) setStatus(orderNo, "COMPLETED");
            else if (!order.status().equals("COMPLETED")) throw conflict("订单不可确认收货");
            return new Status("COMPLETED");
        });
    }

    public Status acceptReturn(String orderNo) {
        tx.executeWithoutResult(t -> {
            var order = locked(orderNo, null);
            if (!order.status().equals("AWAITING_RETURN")) throw conflict("订单未在等待退货验收");
            inventory(orderNo, "RETURN");
            requestRefund(order, payment(order), "RETURN_ACCEPTED", false);
        });
        runRefund(orderNo);
        return status(orderNo);
    }

    @Scheduled(fixedDelayString="${mall.orders.recovery-interval-ms:60000}")
    public void recover() {
        var closing = db.queryForList("""
                SELECT order_no FROM mall_order
                WHERE (status='PENDING_PAYMENT' AND expires_at<=CURRENT_TIMESTAMP(6))
                   OR (status='CLOSING' AND next_retry_at<=CURRENT_TIMESTAMP(6))
                ORDER BY COALESCE(next_retry_at,expires_at),order_no LIMIT 100
                """, String.class);
        for (var no : closing) {
            try { checkTimeout(no); }
            catch (RuntimeException ex) { log.error("订单 {} 关单补查失败", no, ex); }
        }
        var refunding = db.queryForList("""
                SELECT p.order_no FROM mall_refund r JOIN mall_payment p ON p.merchant_no=r.merchant_no
                WHERE r.status='REQUESTED' AND r.next_retry_at<=CURRENT_TIMESTAMP(6)
                ORDER BY r.next_retry_at,r.refund_no LIMIT 100
                """, String.class);
        for (var no : refunding) {
            try { runRefund(no); }
            catch (RuntimeException ex) { log.error("订单 {} 退款补查失败", no, ex); }
        }
    }

    private void inventory(String orderNo, String action) {
        var items = db.query("SELECT product_id,quantity FROM mall_order_item WHERE order_no=? ORDER BY product_id",
                (rs, row) -> new Item(rs.getString(1), rs.getInt(2)), orderNo);
        if (items.isEmpty()) throw new IllegalStateException("订单无明细 " + orderNo);
        for (var item : items) {
            int qty = item.quantity();
            int changed = switch (action) {
                case "SHIP" -> db.update("""
                        UPDATE mall_sku SET on_hand=on_hand-?, locked=locked-?
                        WHERE product_id=? AND locked>=? AND on_hand>=?
                        """, qty, qty, item.product(), qty, qty);
                case "RELEASE" -> db.update("UPDATE mall_sku SET locked=locked-? WHERE product_id=? AND locked>=?",
                        qty, item.product(), qty);
                case "RETURN" -> db.update("UPDATE mall_sku SET on_hand=on_hand+? WHERE product_id=?", qty, item.product());
                default -> throw new IllegalArgumentException(action);
            };
            if (changed != 1) throw new IllegalStateException("库存与订单不一致 " + orderNo + "/" + item.product());
            db.update("INSERT INTO mall_stock_flow(product_id,action,business_no,quantity) VALUES(?,?,?,?)",
                    item.product(), action, orderNo, qty);
        }
    }

    private Payment payment(Order order) {
        var rows = db.query("""
                SELECT channel,merchant_no,amount,currency,status,channel_no,paid_at FROM mall_payment WHERE order_no=?
                """, (rs, row) -> {
            var paid = rs.getTimestamp(7);
            return new Payment(rs.getString(1), new Intent(rs.getString(2), rs.getBigDecimal(3),
                    rs.getString(4), order.expiresAt()), rs.getString(5), rs.getString(6),
                    paid == null ? null : paid.toInstant());
        }, order.no());
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private Order locked(String no, Long buyer) {
        var order = readOrder(no, true);
        if (buyer != null && order.owner() != buyer) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return order;
    }

    private Order readOrder(String no, boolean lock) {
        var orders = db.query("SELECT order_no,account_id,status,expires_at,total_amount FROM mall_order WHERE order_no=?"
                        + (lock ? " FOR UPDATE" : ""), (rs, row) -> new Order(rs.getString(1), rs.getLong(2),
                        rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getBigDecimal(5)), no);
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return orders.getFirst();
    }

    private String orderForMerchant(String merchantNo) {
        var orders = db.queryForList("SELECT order_no FROM mall_payment WHERE merchant_no=?", String.class, merchantNo);
        if (orders.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return orders.getFirst();
    }

    private Status status(String no) { return new Status(readOrder(no, false).status()); }

    private void setStatus(String no, String status) {
        db.update("UPDATE mall_order SET status=?, next_retry_at=NULL WHERE order_no=?", status, no);
    }

    private Instant now() { return db.queryForObject("SELECT CURRENT_TIMESTAMP(6)", Timestamp.class).toInstant(); }
    private Timestamp retryTime() { return Timestamp.from(now().plusSeconds(30)); }
    private static Instant micros(Instant value) { return value.truncatedTo(java.time.temporal.ChronoUnit.MICROS); }

    private PaymentChannel channel(Payment p) {
        return channels.stream().filter(c -> c.name().equals(p.channel())).findFirst().orElseThrow(OrderLifecycle::unavailable);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "支付渠道暂不可用");
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
