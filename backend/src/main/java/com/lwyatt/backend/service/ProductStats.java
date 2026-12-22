package com.lwyatt.backend.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Facet;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.json.JsonParseException;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.mongodb.autoconfigure.MongoProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

import static com.mongodb.client.model.Accumulators.sum;
import static com.mongodb.client.model.Aggregates.*;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.*;

@Service
public class ProductStats {
    private static final Logger log = LoggerFactory.getLogger(ProductStats.class);
    private static final Duration TTL = Duration.ofMinutes(5);
    private final MongoCollection<Document> products;
    private final StringRedisTemplate redis;
    private final SqlInventory inventory;

    public ProductStats(MongoClient client, MongoProperties properties, StringRedisTemplate redis,
                        ObjectProvider<SqlInventory> inventory) {
        products = client.getDatabase(Objects.requireNonNull(properties.getMongoClientDatabase())).getCollection("products");
        this.redis = redis;
        this.inventory = inventory.getIfAvailable();
    }

    public record Result(Document stats, String cache, long ttlSeconds) {}

    public Result query(String category) {
        String key = "mall:stats:v1:" + products.getNamespace().getDatabaseName()
                + (inventory == null ? ":legacy:" : ":sql:") + category;
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                Long remaining = redis.getExpire(key);
                return new Result(Document.parse(cached), "HIT", remaining == null ? 0 : Math.max(0, remaining));
            }
        } catch (DataAccessException | JsonParseException e) {
            log.warn("统计缓存读取失败，直接聚合", e);
            return new Result(aggregate(category), "BYPASS", 0);
        }
        Document stats = aggregate(category);
        try {
            redis.opsForValue().set(key, stats.toJson(), TTL);
            return new Result(stats, "MISS", TTL.toSeconds());
        } catch (DataAccessException e) {
            log.warn("统计缓存写入失败", e);
            return new Result(stats, "BYPASS", 0);
        }
    }

    private Document aggregate(String category) {
        // 切换库存模式后，在售状态由 MySQL 维护，仍在 MongoDB 中按商品资料聚合。
        Bson visible = inventory == null ? ManagedProducts.ON_SALE :
                in("_id", inventory.listed(ProductCatalog.SortOrder.RECOMMENDED, 0, Integer.MAX_VALUE)
                        .stream().map(sku -> new ObjectId(sku.id())).toList());
        Bson filter = category.equals("all") ? visible : and(visible, eq("category", category));
        var byCount = sort(orderBy(descending("count"), ascending("_id")));
        var day = new Document("$dateToString", new Document("date", "$createdAt")
                .append("format", "%Y-%m-%d").append("timezone", "Asia/Shanghai"));
        return products.aggregate(List.of(
                match(filter),
                facet(
                        new Facet("categories", group("$category", sum("count", 1)), byCount),
                        new Facet("brands", match(regex("brand", "\\S")), group("$brand", sum("count", 1)),
                                byCount, limit(5)),
                        new Facet("days", match(type("createdAt", org.bson.BsonType.DATE_TIME)),
                                group(day, sum("count", 1)), sort(descending("_id")), limit(7))
                ))).first();
    }
}
