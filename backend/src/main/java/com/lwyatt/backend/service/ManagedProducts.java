package com.lwyatt.backend.service;

import com.lwyatt.backend.mapper.AccountMapper.Profile;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import jakarta.annotation.PostConstruct;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.DependsOn;
import org.springframework.boot.mongodb.autoconfigure.MongoProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.exclude;
import static com.mongodb.client.model.Projections.include;
import static com.mongodb.client.model.Sorts.descending;
import static com.mongodb.client.model.Updates.*;
import static org.springframework.http.HttpStatus.*;

@Service
@DependsOn("inventoryMigration")
public class ManagedProducts {
    static final Bson ON_SALE = and(eq("status", "listed"), eq("deletedAt", null));
    private static final Bson ACTIVE = eq("deletedAt", null);
    private static final Bson DELETED = ne("deletedAt", null);
    private static final Map<String, Integer> BASIC = Map.of(
            "name", 160, "description", 4000, "image", 2048, "category", 32, "spec", 256, "brand", 128, "tag", 64);
    private static final Map<String, Integer> DETAIL = Map.of("title", 160, "text", 4000, "image", 2048, "alt", 256);
    private final MongoCollection<Document> products;
    private final SqlInventory inventory;

    public ManagedProducts(MongoClient client, MongoProperties properties, ObjectProvider<SqlInventory> sql) {
        inventory = sql.getIfAvailable();
        products = client.getDatabase(Objects.requireNonNull(properties.getMongoClientDatabase())).getCollection("products");
    }

    @PostConstruct
    void migrateCatalog() {
        if (inventory != null) return;
        // 原目录中每件商品均公开销售。只补缺失字段，重启保留新草稿、删除标记与实际库存。
        var missing = or(exists("status", false), exists("stock", false), exists("createdAt", false));
        var fields = new Document("status", new Document("$ifNull", List.of("$status", "listed")))
                .append("stock", new Document("$ifNull", List.of("$stock", 0)))
                .append("createdAt", new Document("$ifNull", List.of("$createdAt", new Document("$toDate", "$_id"))));
        products.updateMany(missing, List.of(new Document("$set", fields)));
    }

    public List<Document> list(boolean trash) {
        if (inventory != null) {
            var rows = products.find().projection(exclude("history", "details", "stock", "price", "status", "deletedAt", "deletedBy", "deletedByName")).into(new ArrayList<>());
            for (var row : rows) {
                if (Boolean.TRUE.equals(row.remove("needsSku"))) finishDraft(row.getObjectId("_id"));
            }
            var skus = inventory.findAll(rows.stream().map(row -> row.getObjectId("_id").toHexString()).toList());
            var result = new ArrayList<Document>();
            for (var row : rows) {
                var oid = row.getObjectId("_id");
                var sku = skus.get(oid.toHexString());
                if (sku == null || (sku.deletedAt() != null) != trash) continue;
                row.put("_id", sku.id());
                row.putIfAbsent("createdAt", oid.getDate());
                result.add(sku.staffFields(row));
            }
            String key = trash ? "deletedAt" : "createdAt";
            result.sort(Comparator.comparing((Document row) -> row.getDate(key)).thenComparing(row -> row.getString("_id")).reversed());
            return result;
        }
        return products.find(trash ? DELETED : ACTIVE).projection(exclude("history", "details"))
                .sort(descending(trash ? "deletedAt" : "createdAt", "_id"))
                .map(row -> { row.put("_id", row.getObjectId("_id").toHexString()); return row; }).into(new ArrayList<>());
    }

    public List<Document> history(ObjectId id, Profile actor) {
        if (inventory != null) {
            var sku = inventory.find(id.toHexString());
            if (sku == null || (sku.deletedAt() != null && !"admin".equals(actor.role()))) throw new ResponseStatusException(NOT_FOUND);
            var product = products.find(eq("_id", id)).projection(include("history")).first();
            if (product == null) throw new ResponseStatusException(NOT_FOUND);
            var events = new ArrayList<>(product.getList("history", Document.class, List.of()));
            events.removeIf(entry -> "receive".equals(entry.getString("action")));
            events.addAll(inventory.history(id.toHexString()));
            events.sort(Comparator.comparing(entry -> entry.getDate("at")));
            return events;
        }
        var filter = "admin".equals(actor.role()) ? eq("_id", id) : and(eq("_id", id), ACTIVE);
        var product = products.find(filter).projection(include("history")).first();
        if (product == null) throw new ResponseStatusException(NOT_FOUND);
        return product.getList("history", Document.class, List.of());
    }

    public Document editable(ObjectId id) {
        var fields = new ArrayList<>(BASIC.keySet());
        fields.addAll(List.of("details", "revision"));
        var sku = inventory == null ? null : inventory.find(id.toHexString());
        if (inventory != null && (sku == null || sku.deletedAt() != null)) throw new ResponseStatusException(NOT_FOUND);
        var product = products.find(inventory == null ? and(eq("_id", id), ACTIVE) : eq("_id", id)).projection(include(fields)).first();
        if (product == null) throw new ResponseStatusException(NOT_FOUND);
        product.put("_id", id.toHexString());
        return sku == null ? product : sku.staffFields(product);
    }

    private static Document basicFields(Map<String,Object> fields) {
        if (fields.isEmpty()) throw invalid();
        var result = new Document();
        fields.forEach((key, value) -> {
            if (key.equals("details")) {
                if (!(value instanceof List<?> blocks) || blocks.size() > 64) throw invalid();
                result.put(key, blocks.stream().map(ManagedProducts::detailBlock).toList());
                return;
            }
            String text = textField(BASIC, key, value);
            if (key.equals("name") && text.isEmpty()) throw invalid();
            if (key.equals("category") && !Set.of("game","gear","figure","merch").contains(text)) throw invalid();
            result.put(key, text);
        });
        return result;
    }

    private static Document detailBlock(Object value) {
        if (!(value instanceof Map<?, ?> fields)) throw invalid();
        var block = new Document();
        fields.forEach((key, field) -> {
            if (!(key instanceof String name)) throw invalid();
            var text = textField(DETAIL, name, field);
            if (!text.isEmpty()) block.put(name, text);
        });
        if (Collections.disjoint(block.keySet(), List.of("title", "text", "image"))) throw invalid();
        return block;
    }

    private static String textField(Map<String, Integer> limits, String key, Object value) {
        var limit = limits.get(key);
        if (limit == null || !(value instanceof String s) || s.length() > limit) throw invalid();
        var text = s.strip();
        if (key.equals("image") && !text.isEmpty() && !(text.startsWith("/media/products/")
                || text.startsWith("https://") || text.startsWith("http://"))) throw invalid();
        return text;
    }

    private static Document event(ObjectId id, Profile actor, String action) {
        return new Document("productId", id.toHexString()).append("action", action).append("actorId", actor.id())
                .append("actorName", actor.label()).append("at", new Date());
    }

    public String create(Map<String,Object> fields, Profile actor) {
        var product = basicFields(fields);
        if (!product.containsKey("name")) throw invalid();
        var id = new ObjectId();
        var event = event(id, actor, "create");
        product.append("_id", id).append("creatorId", actor.id()).append("creatorName", actor.label())
                .append("createdAt", event.get("at")).append("revision", 1L).append("history", List.of(event));
        if (inventory == null) products.insertOne(product.append("stock", 0L).append("status", "draft"));
        else {
            products.insertOne(product.append("needsSku", true));
            finishDraft(id);
        }
        return id.toHexString();
    }

    private void finishDraft(ObjectId id) {
        inventory.ensureDraft(id.toHexString());
        products.updateOne(and(eq("_id", id), eq("needsSku", true)), unset("needsSku"));
    }

    public void edit(ObjectId id, Map<String,Object> fields, Profile actor) {
        if (inventory == null) editContent(id, fields, actor, 0L, ACTIVE);
        else inventory.editActive(id.toHexString(), revision -> editContent(id, fields, actor, revision, new Document()));
    }

    private void editContent(ObjectId id, Map<String, Object> fields, Profile actor, long managementRevision, Bson condition) {
        var input = new HashMap<>(fields);
        if (input.containsKey("expectedRevision")) {
            Object version = input.remove("expectedRevision");
            if (!(version instanceof Integer || version instanceof Long) || ((Number) version).longValue() < 0) throw invalid();
            long revision = ((Number) version).longValue() - managementRevision;
            var matches = eq("revision", revision);
            condition = and(condition, revision == 0 ? or(matches, exists("revision", false)) : matches);
        }
        var changes = new ArrayList<Bson>();
        basicFields(input).forEach((key, value) -> changes.add(set(key, value)));
        change(id, condition, combine(changes), event(id, actor, "edit"));
    }

    public void price(ObjectId id, Object value, Profile actor) {
        if (!(value instanceof Number n)) throw invalid();
        var price = new BigDecimal(n.toString()).stripTrailingZeros();
        if (price.signum() <= 0 || price.scale() > 2 || price.compareTo(BigDecimal.valueOf(99999999)) > 0) throw invalid();
        if (inventory != null) { inventory.price(id.toHexString(), price, actor); return; }
        change(id, ACTIVE, set("price", price.doubleValue()), event(id, actor, "price").append("price", price.doubleValue()));
    }

    public void publish(ObjectId id, String status, Profile actor) {
        if (inventory != null) { inventory.publish(id.toHexString(), status, actor); return; }
        Bson condition = switch (status) {
            case "listed" -> and(ACTIVE, ne("status","listed"), gt("price", 0));
            case "unlisted" -> ON_SALE;
            default -> throw invalid();
        };
        change(id, condition, set("status", status), event(id, actor, status));
    }

    public void delete(ObjectId id, Profile actor) {
        if (inventory != null) { inventory.trash(id.toHexString(), false, actor); return; }
        var event = event(id, actor, "delete");
        change(id, ACTIVE, combine(set("deletedAt", event.get("at")), set("deletedBy", actor.id()),
                set("deletedByName", actor.label()), set("status", "unlisted")), event);
    }

    public void restore(ObjectId id, Profile actor) {
        if (inventory != null) { inventory.trash(id.toHexString(), true, actor); return; }
        change(id, DELETED, combine(unset("deletedAt"), unset("deletedBy"), unset("deletedByName"),
                set("status", "unlisted")), event(id, actor, "restore"));
    }

    public void receive(ObjectId id, Object quantity, String key, Profile actor) {
        if (!(quantity instanceof Integer count) || count < 1 || !key.matches("[a-zA-Z0-9_-]{16,80}")) throw invalid();
        if (inventory != null) { inventory.receive(id.toHexString(), count, key, actor); return; }
        var receipt = event(id, actor, "receive").append("quantity", count).append("requestId", key);
        var condition = and(ACTIVE, ne("history.requestId", key), lte("stock", Long.MAX_VALUE - count));
        if (update(id, condition, inc("stock", count.longValue()), receipt)) return;

        // 同商品同请求号只认首次入库，重放须与原操作人和数量完全相同。
        var entry = elemMatch("history", eq("requestId", key));
        var product = products.find(and(eq("_id", id), entry))
                .projection(com.mongodb.client.model.Projections.elemMatch("history", eq("requestId", key))).first();
        if (product != null) {
            var original = product.getList("history", Document.class).getFirst();
            if (count.equals(original.get("quantity")) && original.getLong("actorId") == actor.id()) return;
        }
        throw new ResponseStatusException(CONFLICT, "入库请求冲突或商品状态已变更");
    }

    private void change(ObjectId id, Bson condition, Bson fields, Document event) {
        if (!update(id, condition, fields, event)) throw new ResponseStatusException(CONFLICT, "商品状态已变更或不满足操作条件");
    }

    // 商品状态、审计历史和缓存版本共用一次 MongoDB 单文档原子写入。
    private boolean update(ObjectId id, Bson condition, Bson fields, Document event) {
        return products.updateOne(and(eq("_id", id), condition),
                combine(fields, inc("revision", 1L), push("history", event))).getModifiedCount() == 1;
    }

    public static ResponseStatusException invalid() { return new ResponseStatusException(BAD_REQUEST, "请检查提交字段"); }
}
