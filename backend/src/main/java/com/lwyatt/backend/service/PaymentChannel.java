package com.lwyatt.backend.service;

import java.math.BigDecimal;
import java.time.Instant;

/** All channel operations run outside the mall transaction and use stable merchant IDs on retries. */
public interface PaymentChannel {
    record Intent(String merchantNo, BigDecimal amount, String currency, Instant expiresAt) {}
    enum State { OPEN, UNKNOWN, PAID, CLOSED }
    record Receipt(String merchantNo, BigDecimal amount, String currency, State state,
                   String channelNo, Instant paidAt) {}
    record Checkout(String checkoutUrl) {}
    record Refunded(String refundNo, String merchantNo, BigDecimal amount, String currency, String channelRefundNo) {}

    String name();
    /** Create idempotently. Never reopen a closed merchant number, including when close arrived first. */
    Checkout start(Intent intent);
    Receipt query(Intent intent);
    /** Return CLOSED only after the channel guarantees that this number cannot be charged again. */
    Receipt close(Intent intent);
    /** Return a receipt only on definitive success. Unknown outcomes can be retried with the same refundNo. */
    Refunded refund(String refundNo, Intent intent);
    Receipt verifyNotification(Receipt notification, String signature);
}
