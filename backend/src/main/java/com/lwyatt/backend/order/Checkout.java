package com.lwyatt.backend.order;

import com.lwyatt.backend.mapper.AddressMapper;
import com.lwyatt.backend.service.ProductCatalog;
import com.lwyatt.backend.service.PaymentChannel;
import jakarta.validation.Valid;
import org.bson.Document;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.*;

@Service
public class Checkout {
    public record Item(@NotBlank @Pattern(regexp="[0-9a-fA-F]{24}") String productId, @Positive int quantity) {}
    public record Submit(@NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{1,80}") String requestId,
                         @Positive long addressId, @NotBlank @Pattern(regexp="[0-9a-f]{64}") String quoteId,
                         @NotEmpty List<@Valid @NotNull Item> items) {}
    public record Line(String productId, String name, String image, String spec, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal unitPrice, int quantity, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal subtotal,
                       long available, String problem) {}
    public record Quote(List<Line> items, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal freight, @JsonFormat(shape=JsonFormat.Shape.STRING) BigDecimal total, String quoteId,
                        List<Line> shortages, boolean orderingEnabled) {}
    public record Created(String orderNo) {}
    public static final class QuoteChanged extends RuntimeException {
        private final Quote quote;
        QuoteChanged(Quote quote) { this.quote = quote; }
        public Quote quote() { return quote; }
    }

    private final JdbcTemplate db;
    private final AddressMapper addresses;
    private final ProductCatalog catalog;
    private final TransactionTemplate transactions;
    private final boolean enabled;
    private final Duration paymentWindow;
    private final boolean sqlInventory;

    public Checkout(JdbcTemplate db, AddressMapper addresses, ProductCatalog catalog, TransactionTemplate transactions,
                    List<PaymentChannel> paymentChannels,
                    @Value("${mall.orders.enabled:false}") boolean enabled,
                    @Value("${mall.orders.payment-window:PT15M}") Duration paymentWindow,
                    @Value("${mall.inventory.mode:legacy}") String inventoryMode) {
        this.db = db;
        this.addresses = addresses;
        this.catalog = catalog;
        this.transactions = transactions;
        this.sqlInventory = "sql".equals(inventoryMode);
        this.enabled = enabled && sqlInventory && paymentChannels.size() == 1;
        if (paymentWindow.isZero() || paymentWindow.isNegative()) throw new IllegalArgumentException("支付时限必须大于零");
        this.paymentWindow = paymentWindow;
    }

    private SortedMap<String,Integer> selection(List<Item> items) {
        var sorted = new TreeMap<String,Integer>();
        for (Item item : items) {
            if (sorted.put(item.productId().toLowerCase(Locale.ROOT), item.quantity()) != null)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "同一种商品只能提交一次");
        }
        return sorted;
    }

    private static String hash(String content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private long buyer(String username, boolean lock) {
        var ids = db.queryForList("SELECT id FROM mall_account WHERE username=? AND enabled=TRUE AND role='customer'"
                + (lock ? " FOR UPDATE" : ""), Long.class, username);
        if (ids.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return ids.getFirst();
    }

    public Quote preview(String username, List<Item> items) {
        var selected = selection(items);
        return quote(buyer(username, false), selected, descriptions(selected), false);
    }

    private Map<String,Document> descriptions(SortedMap<String,Integer> selected) {
        var descriptions = new HashMap<String,Document>();
        for (var doc : catalog.summaries(List.copyOf(selected.keySet()))) descriptions.put(doc.getString("_id"), doc);
        return descriptions;
    }

    private record Stock(BigDecimal price, boolean listed, long available) {}

    private Quote quote(long accountId, SortedMap<String,Integer> selected, Map<String,Document> descriptions, boolean lock) {
        var lines = new ArrayList<Line>();
        var prices = new StringBuilder();
        BigDecimal total = BigDecimal.ZERO;
        for (var entry : selected.entrySet()) {
            String id = entry.getKey();
            int quantity = entry.getValue();
            var doc = descriptions.getOrDefault(id, new Document());
            Stock sku;
            if (sqlInventory) {
                var rows = db.query("SELECT unit_price, status='listed' AND deleted_at IS NULL, on_hand-locked FROM mall_sku WHERE product_id=?"
                                + (lock ? " FOR UPDATE" : ""),
                        (rs,i) -> new Stock(rs.getBigDecimal(1), rs.getBoolean(2), rs.getLong(3)), id);
                sku = rows.isEmpty() ? new Stock(BigDecimal.ZERO, false, 0) : rows.getFirst();
            } else {
                Object price = doc.get("price");
                sku = new Stock(price == null ? BigDecimal.ZERO : new BigDecimal(price.toString()), Boolean.TRUE.equals(doc.get("available")), ((Number) doc.getOrDefault("stock", 0)).longValue());
            }
            var bag = db.queryForList("SELECT quantity FROM mall_bag_item WHERE account_id=? AND product_id=?" + (lock ? " FOR UPDATE" : ""),
                    Integer.class, accountId, id);
            String problem = null;
            if (!sku.listed()) problem = "商品已下架";
            else if (bag.isEmpty() || bag.getFirst() < quantity) problem = "购物袋数量不足";
            else if (sku.available() < quantity) problem = "可售库存不足";
            BigDecimal subtotal = sku.price().multiply(BigDecimal.valueOf(quantity));
            lines.add(new Line(id, Objects.toString(doc.get("name"), id), doc.getString("image"), doc.getString("spec"),
                    sku.price(), quantity, subtotal, sku.available(), problem));
            total = total.add(subtotal);
            prices.append(id).append('/').append(quantity).append('/').append(sku.price().toPlainString()).append('|');
        }
        // 现有结算没有运费规则，本版为统一包邮。
        BigDecimal freight = new BigDecimal("0.00");
        return new Quote(List.copyOf(lines), freight, total.add(freight), hash(prices + freight.toPlainString()),
                lines.stream().filter(line -> line.problem() != null).toList(), enabled);
    }

    private Created replay(long accountId, String requestId, String fingerprint) {
        var results = db.query("SELECT order_no,request_hash FROM mall_order WHERE account_id=? AND request_id=?", (rs,i) -> {
            if (!fingerprint.equals(rs.getString(2))) throw new ResponseStatusException(HttpStatus.CONFLICT, "请求号已用于不同的订单内容");
            return new Created(rs.getString(1));
        }, accountId, requestId);
        return results.isEmpty() ? null : results.getFirst();
    }

    public Created create(String username, Submit request) {
        var selected = selection(request.items());
        long accountId = buyer(username, false);
        String fingerprint = hash(request.addressId() + "|" + request.quoteId() + "|" + selected);
        var existing = replay(accountId, request.requestId(), fingerprint);
        if (existing != null) return existing;
        if (!enabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "下单暂未开放");
        var descriptions = descriptions(selected);
        return transactions.execute(tx -> {
            // 与地址簿共用账号锁。同一买家的重试先读取已提交订单，再校验已经扣减的购物袋。
            if (buyer(username, true) != accountId) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            var concurrent = replay(accountId, request.requestId(), fingerprint);
            if (concurrent != null) return concurrent;
            var address = addresses.find(username, request.addressId());
            if (address == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "收货地址无效");
            var current = quote(accountId, selected, descriptions, true);
            if (!request.quoteId().equals(current.quoteId()) || !current.shortages().isEmpty()) throw new QuoteChanged(current);

            String orderNo = UUID.randomUUID().toString();
            Timestamp now = db.queryForObject("SELECT CURRENT_TIMESTAMP(6)", Timestamp.class);
            Timestamp expires = Timestamp.from(now.toInstant().plus(paymentWindow));
            db.update("""
                    INSERT INTO mall_order(order_no,account_id,request_id,request_hash,status,expires_at,total_amount,freight,recipient,phone,region,detail)
                    VALUES (?,?,?,?,'PENDING_PAYMENT',?,?,?,?,?,?,?)
                    """, orderNo, accountId, request.requestId(), fingerprint, expires, current.total(), current.freight(),
                    address.recipient(), address.phone(), address.region(), address.detail());
            for (var line : current.items()) {
                int qty = line.quantity();
                String id = line.productId();
                if (db.update("""
                        UPDATE mall_sku SET locked=locked+? WHERE product_id=? AND status='listed'
                        AND deleted_at IS NULL AND on_hand-locked>=?
                        """, qty, id, qty) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "库存已变更");
                db.update("INSERT INTO mall_order_item(order_no,product_id,product_name,unit_price,quantity) VALUES(?,?,?,?,?)",
                        orderNo, id, line.name(), line.unitPrice(), qty);
                db.update("INSERT INTO mall_stock_flow(product_id,action,business_no,quantity) VALUES(?,'LOCK',?,?)", id, orderNo, qty);
                if (db.update("DELETE FROM mall_bag_item WHERE account_id=? AND product_id=? AND quantity=?", accountId, id, qty) == 0
                        && db.update("UPDATE mall_bag_item SET quantity=quantity-? WHERE account_id=? AND product_id=? AND quantity>?",
                        qty, accountId, id, qty) != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "购物袋已变更");
            }
            db.update("INSERT INTO mall_outbox(event_id,order_no,expires_at) VALUES(?,?,?)", UUID.randomUUID().toString(), orderNo, expires);
            return new Created(orderNo);
        });
    }
}
