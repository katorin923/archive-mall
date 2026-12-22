package com.lwyatt.backend.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Facet;
import org.bson.BSONException;
import org.bson.Document;
import org.bson.json.JsonMode;
import org.bson.json.JsonParseException;
import org.bson.json.JsonWriterSettings;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.mongodb.autoconfigure.MongoProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Aggregates.count;
import static com.mongodb.client.model.Aggregates.facet;
import static com.mongodb.client.model.Aggregates.limit;
import static com.mongodb.client.model.Aggregates.match;
import static com.mongodb.client.model.Aggregates.project;
import static com.mongodb.client.model.Aggregates.sort;
import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.in;
import static com.lwyatt.backend.service.ManagedProducts.ON_SALE;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Sorts.descending;
import static com.mongodb.client.model.Sorts.orderBy;

/** Redis 缓存商品详情，MongoDB 提供商品原始资料以及收藏和购物袋使用的批量摘要。 */
@Service
public class ProductCatalog {
    /** 记录读写商品缓存时的异常，供排查回源情况。 */
    private static final Logger log = LoggerFactory.getLogger(ProductCatalog.class);
    /** 商品详情写入或命中缓存后保留的时间。 */
    private static final Duration DETAIL_TTL = Duration.ofMinutes(30);
    /** 使用 MongoDB 扩展 JSON，使缓存往返后仍能识别 BSON 数值类型。 */
    private static final JsonWriterSettings CACHE_JSON = JsonWriterSettings.builder()
            .outputMode(JsonMode.EXTENDED).build();
    /** 复用拼接商品可搜索字段的聚合表达式。 */
    private static final Document SEARCH_TEXT = searchText();
    private static final List<String> SUMMARY = List.of("name","image","description","category","tag","brand","spec","price");
    /** 按商品 ID 和当前数据版本缓存公开详情。 */
    private final StringRedisTemplate redis;
    private final SqlInventory inventory;
    /** 提供商品列表、搜索和详情的源数据集合。 */
    private final MongoCollection<Document> products;

    /**
     * 在配置的 MongoDB 数据库中选择商品集合，并接入详情缓存。
     * @param client 提供商品数据库连接的 MongoDB 客户端
     * @param properties 指定商品数据库名称的连接配置
     * @param redis 读取、写入并续期商品详情的 Redis 客户端
     */
    public ProductCatalog(MongoClient client, MongoProperties properties, StringRedisTemplate redis, ObjectProvider<SqlInventory> inventory) {
        this.inventory = inventory.getIfAvailable();
        String database = Objects.requireNonNull(properties.getMongoClientDatabase(), "请在 MongoDB 连接中指定商品数据库");
        products = client.getDatabase(database).getCollection("products");
        this.redis = redis;
    }

    /**
     * 将文档中的 BSON 主键原地转为 JSON 接口和 MySQL 明细使用的字符串。
     * @param product 刚从 MongoDB 读取、主键仍为 ObjectId 的商品文档
     * @return 同一文档，其 {@code _id} 已转为 24 位十六进制字符串
     */
    private Document forApi(Document product) {
        product.put("_id", product.getObjectId("_id").toHexString());
        return product;
    }

    /**
     * 读取整个目录的商品摘要，略去较大的图文详情字段。
     * @return 按商品 ID 升序排列的摘要列表
     */
    public List<Document> list() {
        if (inventory != null) return sqlSummaries(inventory.listed(SortOrder.RECOMMENDED, 0, Integer.MAX_VALUE));
        return products.find(ON_SALE).projection(include(SUMMARY)).sort(ascending("_id"))
                .map(this::forApi).into(new ArrayList<>());
    }

    /** 商品搜索支持的排序方式。价格相同时按商品 ID 升序打破平局。 */
    public enum SortOrder {
        /** 按商品 ID 升序。 */
        RECOMMENDED,
        /** 按价格从低到高。 */
        PRICE_ASC,
        /** 按价格从高到低。 */
        PRICE_DESC
    }

    /**
     * 商品搜索的分页结果。
     * @param items 当前页的商品摘要，超出末页时为空列表
     * @param total 所有页中符合本次筛选条件的商品总数
     */
    public record SearchPage(List<Document> items, long total) {}

    /**
     * 将名称、品牌、标签、规格、描述和中文分类名拼为可跨字段匹配的文本。
     * @return 在 MongoDB 查询中求值的字符串拼接表达式
     */
    private static Document searchText() {
        var parts = new ArrayList<Object>();
        for (String field : List.of("$name", "$brand", "$tag", "$spec", "$description")) {
            parts.add(new Document("$ifNull", List.of(field, "")));
            parts.add(" ");
        }
        var categoryNames = Map.of("game", "游戏卡带", "gear", "数码好物", "figure", "手办模型", "merch", "动漫周边");
        var branches = categoryNames.entrySet().stream().map(entry ->
                new Document("case", new Document("$eq", List.of("$category", entry.getKey())))
                        .append("then", entry.getValue())).toList();
        parts.add(new Document("$switch", new Document("branches", branches).append("default", "")));
        return new Document("$concat", parts);
    }

    /**
     * 在 MongoDB 中筛选、排序并分页，一次聚合同时取出本页摘要和匹配总数。
     * @param query 忽略大小写、按字面匹配的连续文本，空白表示全部
     * @param category 精确匹配的分类代码，空白表示全部分类
     * @param sortOrder 推荐顺序或价格顺序
     * @param page 从 1 开始的页码
     * @param pageSize 每页最多返回的商品数
     * @return 当前页摘要与分页前的匹配总数
     */
    public SearchPage search(String query, String category, SortOrder sortOrder, int page, int pageSize) {
        var filter = new Document();
        if (!category.isBlank()) filter.append("category", category.strip());
        if (!query.isBlank()) {
            var contains = new Document("input", SEARCH_TEXT)
                    .append("regex", Pattern.quote(query.strip())).append("options", "i");
            filter.append("$expr", new Document("$regexMatch", contains));
        }
        long offset = (long) (page - 1) * pageSize;
        if (inventory != null) {
            if (filter.isEmpty()) {
                var rows = inventory.listed(sortOrder, offset, pageSize);
                return new SearchPage(sqlSummaries(rows), inventory.countListed());
            }
            var matches = products.find(filter).projection(include("_id")).map(row -> row.getObjectId("_id").toHexString()).into(new ArrayList<>());
            Comparator<SqlInventory.Sku> byId = Comparator.comparing(SqlInventory.Sku::id);
            Comparator<SqlInventory.Sku> byPrice = Comparator.comparing(SqlInventory.Sku::price);
            var order = switch (sortOrder) {
                case RECOMMENDED -> byId;
                case PRICE_ASC -> byPrice.thenComparing(byId);
                case PRICE_DESC -> byPrice.reversed().thenComparing(byId);
            };
            var visible = inventory.findAll(matches).values().stream().filter(SqlInventory.Sku::listed).sorted(order).toList();
            return new SearchPage(sqlSummaries(visible.stream().skip(offset).limit(pageSize).toList()), visible.size());
        }
        var order = switch (sortOrder) {
            case RECOMMENDED -> ascending("_id");
            case PRICE_ASC -> ascending("price", "_id");
            case PRICE_DESC -> orderBy(descending("price"), ascending("_id"));
        };
        // 当前页和总数来自同一批匹配记录，超过末页时也能返回总数。
        var result = products.aggregate(List.of(
                match(and(ON_SALE, filter)), sort(order), project(include(SUMMARY)),
                facet(new Facet("items", new Document("$skip", offset), limit(pageSize)),
                        new Facet("count", count("value"))))).first();
        var items = result.getList("items", Document.class).stream().map(this::forApi).toList();
        var count = result.getList("count", Document.class);
        long total = count.isEmpty() ? 0 : count.getFirst().get("value", Number.class).longValue();
        return new SearchPage(items, total);
    }

    /** 按 MySQL 的排序返回对应的商品图文。 */
    private List<Document> sqlSummaries(List<SqlInventory.Sku> skus) {
        var result = new ArrayList<Document>();
        for (int i = 0; i < skus.size(); i += 500) {
            var batch = skus.subList(i, Math.min(skus.size(), i + 500));
            var ids = batch.stream().map(sku -> new ObjectId(sku.id())).toList();
            var content = new HashMap<String, Document>();
            for (var row : products.find(in("_id", ids)).projection(include(SUMMARY))) {
                forApi(row);
                content.put(row.getString("_id"), row);
            }
            for (var sku : batch) {
                var row = content.get(sku.id());
                if (row != null) result.add(sku.publicFields(row));
            }
        }
        return result;
    }

    /**
     * 读取完整商品详情。缓存命中时续期，未命中或读取缓存失败时查询 MongoDB。
     * @param id 目标商品的 MongoDB 主键
     * @return 含图文详情的商品文档，商品不存在时为 {@code null}
     */
    public Document find(ObjectId id) {
        String hex = id.toHexString();
        var sku = inventory == null ? null : inventory.find(hex);
        if (inventory != null && (sku == null || !sku.listed())) return null;
        var visible = inventory == null ? and(eq("_id", id), ON_SALE) : eq("_id", id);
        Document state = products.find(visible).projection(include("revision")).first();
        if (state == null) return null;
        String key = (inventory == null ? "mall:product:v2:" : "mall:product:content:") + hex + ":" + state.getOrDefault("revision", 0);
        try {
            String cached = redis.opsForValue().getAndExpire(key, DETAIL_TTL);
            if (cached != null) {
                Document product = Document.parse(cached);
                if (hex.equals(product.get("_id"))) return sku == null ? product : sku.publicFields(product);
            }
        } catch (DataAccessException | BSONException | JsonParseException | IllegalArgumentException ex) {
            log.warn("商品缓存读取失败，改从 MongoDB 获取", ex);
        }

        var detailFields = new ArrayList<>(SUMMARY);
        detailFields.add("details");
        if (sku != null) detailFields.remove("price");
        Document product = products.find(visible).projection(include(detailFields)).first();
        if (product != null) {
            forApi(product);
            try {
                redis.opsForValue().set(key, product.toJson(CACHE_JSON), DETAIL_TTL);
            } catch (DataAccessException ex) {
                log.warn("商品缓存写入失败，本次请求使用 MongoDB 的结果", ex);
            }
        }
        return sku == null || product == null ? product : sku.publicFields(product);
    }

    /**
     * 新增收藏或加袋前，只查询主键以检查商品是否存在。
     * @param id 待检查的 MongoDB 商品主键
     * @return 商品集合中存在该主键时为 {@code true}
     */
    public boolean exists(ObjectId id) {
        if (inventory != null) {
            var sku = inventory.find(id.toHexString());
            return sku != null && sku.listed();
        }
        return products.find(and(ON_SALE, eq("_id", id))).projection(include("_id")).first() != null;
    }

    public boolean allAvailable(List<ObjectId> ids) {
        var distinct = ids.stream().distinct().toList();
        if (inventory != null) return inventory.findAll(distinct.stream().map(ObjectId::toHexString).toList()).values().stream()
                .filter(SqlInventory.Sku::listed).count() == distinct.size();
        return products.countDocuments(and(ON_SALE, in("_id", distinct))) == distinct.size();
    }

    /**
     * 批量读取列表展示所需的商品资料，查询时略去 {@code details} 图文详情字段。
     * @param ids 按展示顺序排列的商品 ID
     * @return 与输入顺序和长度一致的摘要列表，已移除的商品保留 ID 并显示“商品已下架”
     */
    public List<Document> summaries(List<String> ids) {
        if (ids.isEmpty()) return List.of();
        Map<String, Document> byId = new HashMap<>();
        var objectIds = ids.stream().filter(ObjectId::isValid).map(ObjectId::new).toList();
        var fields = new ArrayList<>(SUMMARY);
        fields.addAll(List.of("status", "deletedAt", "stock"));
        var skus = inventory == null ? null : inventory.findAll(ids);
        for (Document product : products.find(in("_id", objectIds)).projection(include(fields))) {
            boolean available = "listed".equals(product.remove("status")) && product.get("deletedAt") == null;
            product.remove("deletedAt");
            if (skus != null) {
                var sku = skus.get(product.getObjectId("_id").toHexString());
                available = sku != null && sku.listed();
                product.remove("stock");
                if (available) sku.publicFields(product);
            }
            product.put("available", available);
            if (!available) product.remove("price");
            Document summary = forApi(product);
            byId.put(summary.getString("_id"), summary);
        }
        return ids.stream().map(id -> byId.getOrDefault(id, new Document("_id", id).append("name", "商品已下架").append("available", false))).toList();
    }
}
