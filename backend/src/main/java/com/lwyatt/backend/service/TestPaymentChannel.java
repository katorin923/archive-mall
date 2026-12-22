package com.lwyatt.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.util.HexFormat;

@Component
@Profile({"dev & !prod", "test & !prod"})
public class TestPaymentChannel implements PaymentChannel {
    private final JdbcTemplate db;
    private final String signingKey;

    public TestPaymentChannel(JdbcTemplate db, @Value("${mall.payments.test-signing-key:}") String signingKey) {
        this.db = db;
        this.signingKey = signingKey;
    }

    @Override public String name() { return "test"; }

    @Override public Checkout start(Intent intent) {
        ensure(intent, "OPEN");
        return new Checkout(null);
    }

    @Override public Receipt query(Intent intent) {
        var result = db.query("""
                SELECT merchant_no, amount, currency, status, channel_no, paid_at
                FROM mall_test_charge WHERE merchant_no=?
                """, (rs, row) -> {
            var paidAt = rs.getTimestamp("paid_at");
            return new Receipt(rs.getString("merchant_no"), rs.getBigDecimal("amount"),
                    rs.getString("currency"), State.valueOf(rs.getString("status")),
                    rs.getString("channel_no"), paidAt == null ? null : paidAt.toInstant());
        }, intent.merchantNo());
        // start may be in flight. close can fence even an absent merchant number.
        return result.isEmpty() ? new Receipt(intent.merchantNo(), intent.amount(), intent.currency(),
                State.OPEN, null, null) : result.getFirst();
    }

    @Override public Receipt close(Intent intent) {
        ensure(intent, "CLOSED");
        db.update("UPDATE mall_test_charge SET status='CLOSED' WHERE merchant_no=? AND status='OPEN'", intent.merchantNo());
        return query(intent);
    }

    public void capture(String merchantNo) {
        db.update("""
                UPDATE mall_test_charge SET status='PAID', channel_no=?, paid_at=CURRENT_TIMESTAMP(6)
                WHERE merchant_no=? AND status='OPEN' AND CURRENT_TIMESTAMP(6)<expires_at
                """, "test-" + merchantNo, merchantNo);
    }

    @Override public Refunded refund(String refundNo, Intent intent) {
        db.update("""
                UPDATE mall_test_charge SET refund_no=?
                WHERE merchant_no=? AND status='PAID' AND amount=? AND currency=? AND refund_no IS NULL
                """, refundNo, intent.merchantNo(), intent.amount(), intent.currency());
        var results = db.query("""
                SELECT merchant_no, amount, currency FROM mall_test_charge WHERE merchant_no=? AND refund_no=?
                """, (rs, row) -> new Refunded(refundNo, rs.getString(1), rs.getBigDecimal(2),
                rs.getString(3), "test-" + refundNo), intent.merchantNo(), refundNo);
        return results.isEmpty() ? null : results.getFirst();
    }

    @Override public Receipt verifyNotification(Receipt receipt, String signature) {
        if (signingKey.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "开发渠道未配置回调密钥");
        if (receipt.merchantNo() == null || receipt.amount() == null || receipt.state() != State.PAID
                || receipt.currency() == null || receipt.channelNo() == null || receipt.paidAt() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String payload = String.join("\n", receipt.merchantNo(), receipt.amount().toPlainString(), receipt.currency(),
                receipt.state().name(), receipt.channelNo(), receipt.paidAt().toString());
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            if (!MessageDigest.isEqual(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)), HexFormat.of().parseHex(signature))) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "回调签名无效");
            }
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "回调签名无效");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        return receipt;
    }

    private void ensure(Intent intent, String status) {
        db.update("""
                INSERT INTO mall_test_charge(merchant_no, amount, currency, expires_at, status) VALUES(?,?,?,?,?)
                ON DUPLICATE KEY UPDATE merchant_no=mall_test_charge.merchant_no
                """, intent.merchantNo(), intent.amount(), intent.currency(), Timestamp.from(intent.expiresAt()), status);
    }
}
