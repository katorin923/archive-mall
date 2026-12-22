package com.lwyatt.backend.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import jakarta.annotation.PostConstruct;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.mongodb.autoconfigure.MongoProperties;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.*;

import static com.mongodb.client.model.Projections.include;

/** 旧实例停写后运行。全部 SKU、历史请求号及完成标记一起提交。 */
@Component
@DependsOnDatabaseInitialization
public class InventoryMigration {
    private final MongoCollection<Document> products;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final boolean authorized;
    private final String mode;

    public InventoryMigration(MongoClient mongo, MongoProperties properties, JdbcTemplate db, TransactionTemplate tx,
                              @Value("${mall.inventory.migrate:false}") boolean authorized,
                              @Value("${mall.inventory.mode:legacy}") String mode) {
        products = mongo.getDatabase(Objects.requireNonNull(properties.getMongoClientDatabase())).getCollection("products");
        this.db = db;
        this.tx = tx;
        this.authorized = authorized;
        this.mode = mode;
    }

    @PostConstruct
    public void prepare() {
        tx.executeWithoutResult(status -> {
            boolean completed = Boolean.TRUE.equals(db.queryForObject("SELECT completed FROM mall_inventory_migration WHERE id=1 FOR UPDATE", Boolean.class));
            if ("legacy".equals(mode)) {
                if (completed) throw new IllegalStateException("已切换 MySQL 库存。请设置 mall.inventory.mode=sql。");
                return;
            }
            if (!"sql".equals(mode)) throw new IllegalStateException("mall.inventory.mode 只支持 legacy 或 sql");
            if (completed) return;
            if (!authorized) throw new IllegalStateException("尚未迁移库存。请在旧库存停写后设置 mall.inventory.migrate=true 并重启。");
            int count = 0, receipts = 0;
            var projection = include("stock", "price", "status", "deletedAt", "deletedBy", "deletedByName", "history");
            try (var cursor = products.find().projection(projection).iterator()) {
                while (cursor.hasNext()) {
                    receipts += importProduct(cursor.next());
                    count++;
                }
            }
            db.update("UPDATE mall_inventory_migration SET completed=TRUE WHERE id=1");
            LoggerFactory.getLogger(getClass()).info("已核对 {} 个 SKU 和 {} 条历史入库请求", count, receipts);
        });
    }

    int importProduct(Document document) {
        String id = document.getObjectId("_id").toHexString();
        try {
            long stock = number(document.getOrDefault("stock", 0)).longValueExact();
            BigDecimal price = number(document.getOrDefault("price", 0)).setScale(2);
            String state = (String) document.getOrDefault("status", "listed");
            Date deleted = document.getDate("deletedAt");
            Timestamp deletedAt = deleted == null ? null : new Timestamp(deleted.getTime());
            if (stock < 0 || price.signum() < 0 || !Set.of("draft", "listed", "unlisted").contains(state)
                    || ("listed".equals(state) && deleted == null && price.signum() == 0)) {
                throw new IllegalArgumentException("库存、价格或上架状态无效");
            }
            db.update("""
                    INSERT INTO mall_sku(product_id,unit_price,status,on_hand,deleted_at,deleted_by,deleted_by_name)
                    VALUES (?,?,?,?,?,?,?)
                    """, id, price, state, stock, deletedAt, document.get("deletedBy"), document.get("deletedByName"));
            var history = document.getList("history", Document.class, List.of());
            int receipts = 0;
            for (var entry : history) {
                if (!"receive".equals(entry.getString("action"))) continue;
                String key = Objects.requireNonNull(entry.getString("requestId"));
                long quantity = number(entry.get("quantity")).longValueExact();
                long actor = number(entry.get("actorId")).longValueExact();
                if (quantity <= 0 || !key.matches("[a-zA-Z0-9_-]{16,80}")) throw new IllegalArgumentException("历史入库请求无效 " + key);
                db.update("""
                        INSERT INTO mall_stock_flow(product_id,action,business_no,quantity,actor_id,actor_name,created_at)
                        VALUES (?,'RECEIVE',?,?,?,?,?)
                        """, id, key, quantity, actor, entry.getString("actorName"), new Timestamp(entry.getDate("at").getTime()));
                receipts++;
            }
            long valid = db.queryForObject("""
                    SELECT COUNT(*) FROM mall_sku WHERE product_id=? AND on_hand=? AND locked=0 AND unit_price=?
                    AND status=? AND deleted_at <=> ?
                    """, Long.class, id, stock, price, state, deletedAt);
            long imported = db.queryForObject("SELECT COUNT(*) FROM mall_stock_flow WHERE product_id=? AND action='RECEIVE'", Long.class, id);
            if (valid != 1 || imported != receipts) throw new IllegalStateException("迁移结果与源数据不一致");
            return receipts;
        } catch (RuntimeException error) {
            throw new IllegalStateException("商品库存迁移失败，商品 " + id, error);
        }
    }

    private static BigDecimal number(Object raw) {
        if (raw instanceof Decimal128 decimal) return decimal.bigDecimalValue();
        if (raw instanceof Number n) return new BigDecimal(n.toString());
        throw new IllegalArgumentException("无效的库存或金额");
    }
}
