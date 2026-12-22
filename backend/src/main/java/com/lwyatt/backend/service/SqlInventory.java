package com.lwyatt.backend.service;

import com.lwyatt.backend.mapper.AccountMapper.Profile;
import org.bson.Document;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.*;
import java.util.function.LongConsumer;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
@ConditionalOnProperty(name = "mall.inventory.mode", havingValue = "sql")
public class SqlInventory {
    static final String COLUMNS = "product_id,unit_price,status,on_hand,locked,deleted_at,deleted_by,deleted_by_name,management_revision";
    private static final RowMapper<Sku> SKU = (rs, n) -> new Sku(rs.getString(1), rs.getBigDecimal(2),
            rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getTimestamp(6), rs.getObject(7, Long.class), rs.getString(8), rs.getLong(9));
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;

    public SqlInventory(JdbcTemplate db) {
        this.db = db;
        this.named = new NamedParameterJdbcTemplate(db);
    }

    record Sku(String id, BigDecimal price, String status, long onHand, long locked, Timestamp deletedAt,
               Long deletedBy, String deletedByName, long managementRevision) {
        boolean listed() { return deletedAt == null && "listed".equals(status); }

        Document publicFields(Document row) {
            return row.append("price", price).append("stock", onHand - locked);
        }

        Document staffFields(Document row) {
            publicFields(row);
            row.put("stock", onHand);
            row.put("locked", locked);
            row.put("availableStock", onHand - locked);
            row.put("status", status);
            row.put("deletedAt", deletedAt);
            row.put("deletedBy", deletedBy);
            row.put("deletedByName", deletedByName);
            row.put("revision", ((Number) row.getOrDefault("revision", 0)).longValue() + managementRevision);
            return row;
        }
    }

    Sku find(String id) {
        return db.query("SELECT " + COLUMNS + " FROM mall_sku WHERE product_id=?", SKU, id).stream().findFirst().orElse(null);
    }

    Map<String, Sku> findAll(Collection<String> ids) {
        var found = new HashMap<String, Sku>();
        var all = List.copyOf(ids);
        for (int i = 0; i < all.size(); i += 500) {
            var part = all.subList(i, Math.min(i + 500, all.size()));
            named.query("SELECT " + COLUMNS + " FROM mall_sku WHERE product_id IN (:ids)",
                    Map.of("ids", part), SKU).forEach(row -> found.put(row.id(), row));
        }
        return found;
    }

    List<Sku> listed(ProductCatalog.SortOrder order, long offset, int limit) {
        String sort = switch (order) {
            case RECOMMENDED -> "product_id";
            case PRICE_ASC -> "unit_price,product_id";
            case PRICE_DESC -> "unit_price DESC,product_id";
        };
        return db.query("SELECT " + COLUMNS + " FROM mall_sku WHERE status='listed' AND deleted_at IS NULL ORDER BY "
                + sort + " LIMIT ? OFFSET ?", SKU, limit, offset);
    }

    long countListed() {
        return db.queryForObject("SELECT COUNT(*) FROM mall_sku WHERE status='listed' AND deleted_at IS NULL", Long.class);
    }

    private Sku lock(String id) {
        return db.query("SELECT " + COLUMNS + " FROM mall_sku WHERE product_id=? FOR UPDATE", SKU, id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    @Transactional
    public void editActive(String id, LongConsumer edit) {
        Sku sku = lock(id);
        if (sku.deletedAt() != null) throw conflict();
        edit.accept(sku.managementRevision());
    }

    public void ensureDraft(String id) {
        // 资料写入后进程可能中断；重试仅补建 SKU，保留已登记的价格和库存。
        db.update("INSERT INTO mall_sku (product_id) VALUES (?) ON DUPLICATE KEY UPDATE product_id=mall_sku.product_id", id);
    }

    @Transactional
    public void price(String id, BigDecimal price, Profile actor) {
        int updated = db.update("""
                UPDATE mall_sku SET unit_price=?,management_revision=management_revision+1
                WHERE product_id=? AND deleted_at IS NULL
                """, price, id);
        audit(updated, id, "price", actor, price);
    }

    @Transactional
    public void publish(String id, String status, Profile actor) {
        String requirement = switch (status) {
            case "listed" -> "status <> 'listed' AND unit_price > 0";
            case "unlisted" -> "status = 'listed'";
            default -> throw ManagedProducts.invalid();
        };
        int updated = db.update("UPDATE mall_sku SET status=?,management_revision=management_revision+1 "
                + "WHERE product_id=? AND deleted_at IS NULL AND " + requirement, status, id);
        audit(updated, id, status, actor, null);
    }

    @Transactional
    public void trash(String id, boolean restore, Profile actor) {
        int updated = restore
                ? db.update("""
                    UPDATE mall_sku SET deleted_at=NULL,deleted_by=NULL,deleted_by_name=NULL,status='unlisted',
                    management_revision=management_revision+1 WHERE product_id=? AND deleted_at IS NOT NULL
                    """, id)
                : db.update("""
                    UPDATE mall_sku SET deleted_at=CURRENT_TIMESTAMP(6),deleted_by=?,deleted_by_name=?,status='unlisted',
                    management_revision=management_revision+1 WHERE product_id=? AND deleted_at IS NULL
                    """, actor.id(), actor.label(), id);
        audit(updated, id, restore ? "restore" : "delete", actor, null);
    }

    private void audit(int updated, String id, String action, Profile actor, BigDecimal price) {
        if (updated != 1) throw conflict();
        db.update("INSERT INTO mall_sku_audit (product_id,action,actor_id,actor_name,price) VALUES (?,?,?,?,?)",
                id, action, actor.id(), actor.label(), price);
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(CONFLICT, "商品状态已变更或不满足操作条件");
    }

    @Transactional
    public void receive(String id, int quantity, String requestId, Profile actor) {
        var sku = lock(id);
        var prior = db.query("""
                SELECT quantity,actor_id FROM mall_stock_flow WHERE product_id=? AND action='RECEIVE' AND business_no=? FOR UPDATE
                """, (rs, n) -> rs.getLong(1) == quantity && rs.getLong(2) == actor.id(), id, requestId);
        if (!prior.isEmpty()) {
            if (prior.getFirst()) return;
            throw new ResponseStatusException(CONFLICT, "相同入库请求号的操作人或数量不匹配");
        }
        if (sku.deletedAt() != null || sku.onHand() > Long.MAX_VALUE - quantity) throw conflict();
        db.update("INSERT INTO mall_stock_flow (product_id,action,business_no,quantity,actor_id,actor_name) VALUES (?,'RECEIVE',?,?,?,?)",
                id, requestId, quantity, actor.id(), actor.label());
        db.update("UPDATE mall_sku SET on_hand=on_hand+?,management_revision=management_revision+1 WHERE product_id=?", quantity, id);
    }

    List<Document> history(String id) {
        return db.query("""
                SELECT action,actor_id,actor_name,price,NULL AS quantity,NULL AS business_no,created_at FROM mall_sku_audit WHERE product_id=?
                UNION ALL
                SELECT LOWER(action),actor_id,actor_name,NULL,quantity,business_no,created_at FROM mall_stock_flow WHERE product_id=?
                ORDER BY created_at
                """,(rs,n) -> new Document("productId",id).append("action",rs.getString(1)).append("actorId", rs.getObject(2))
                        .append("actorName", rs.getString(3)).append("price", rs.getBigDecimal(4)).append("quantity", rs.getObject(5))
                        .append("businessNo", rs.getString(6)).append("requestId", rs.getString(6)).append("at", rs.getTimestamp(7)), id, id);
    }
}
