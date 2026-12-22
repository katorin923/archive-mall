package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.ShoppingMapper;
import com.lwyatt.backend.mapper.ShoppingMapper.BagItem;
import com.lwyatt.backend.service.ProductCatalog;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;

/** 处理当前登录账号的收藏和购物袋请求，以会话中的用户名确定数据归属。 */
@RestController
@RequestMapping("/api")
public class ShoppingController {
    /** 读写 MySQL 中的收藏记录和购物袋数量。 */
    private final ShoppingMapper shopping;
    /** 校验商品是否存在，并为列表提供名称、价格等展示信息。 */
    private final ProductCatalog products;

    /**
     * 为收藏和购物袋接口接入账号明细和商品资料两个数据来源。
     * @param shopping 收藏和购物袋的数据访问接口
     * @param products 存储商品详情的目录服务
     */
    public ShoppingController(ShoppingMapper shopping, ProductCatalog products) {
        this.shopping = shopping;
        this.products = products;
    }

    /**
     * 列出“我的收藏”。先取当前账号收藏的商品 ID，再批量读取商品摘要。
     * @param account 当前请求的已登录账号
     * @return 按收藏时间从近到远排列的商品摘要列表
     */
    @GetMapping("/favorites")
    public List<Document> favorites(Principal account) {
        return products.summaries(shopping.favorites(account.getName()));
    }

    /**
     * 将指定商品加入当前账号的收藏。重复收藏同一商品只保留一条记录。
     * @param account 当前请求的已登录账号
     * @param id 要收藏的商品 ID
     * @throws ResponseStatusException 商品不存在时返回 404
     */
    @PutMapping("/favorites/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveFavorite(Principal account, @PathVariable String id) {
        shopping.saveFavorite(account.getName(), requireProduct(id));
    }

    /**
     * 取消当前账号对指定商品的收藏。记录已经移除时，再次请求也会成功。
     * @param account 当前请求的已登录账号
     * @param id 要取消收藏的商品 ID
     * @throws ResponseStatusException 商品 ID 格式无效时返回 404
     */
    @DeleteMapping("/favorites/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFavorite(Principal account, @PathVariable String id) {
        shopping.removeFavorite(account.getName(), objectId(id).toHexString());
    }

    /**
     * 读取当前账号的购物袋，把 MySQL 中的件数和对应商品的摘要合并到同一条明细。
     * @param account 当前请求的已登录账号
     * @return 每种商品一条明细，其中 {@code quantity} 表示该商品在袋中的总件数
     */
    @GetMapping("/bag")
    public List<Document> bag(Principal account) {
        List<BagItem> items = shopping.bag(account.getName());
        List<Document> summaries = products.summaries(items.stream().map(BagItem::productId).toList());
        for (int i = 0; i < items.size(); i++) {
            summaries.get(i).append("quantity", items.get(i).quantity());
        }
        return summaries;
    }

    /**
     * 向购物袋加入一件商品。首次加入时数量为 1，以后每次成功加入都增加 1 件。
     * @param account 当前请求的已登录账号
     * @param id 要加入购物袋的商品 ID
     * @throws ResponseStatusException 商品不存在时返回 404
     * @see ShoppingMapper#addToBag(String, String)
     */
    @PostMapping("/bag/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addToBag(Principal account, @PathVariable String id) {
        shopping.addToBag(account.getName(), requireProduct(id));
    }

    /**
     * 将已有购物袋明细的件数设为给定值。
     * @param account 当前请求的已登录账号
     * @param id 购物袋中要更新的商品 ID
     * @param quantity 更新后的总件数，最少为 1
     * @throws ResponseStatusException 件数小于 1 时返回 400，ID 无效或袋中没有该商品时返回 404
     */
    @PutMapping("/bag/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateBagQuantity(Principal account, @PathVariable String id, @RequestParam int quantity) {
        if (quantity < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (shopping.updateBagQuantity(account.getName(), requireProduct(id), quantity) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /**
     * 删除当前账号的一条购物袋明细，重复删除也返回成功。
     * @param account 当前请求的已登录账号
     * @param id 要从购物袋中移除的商品 ID
     * @throws ResponseStatusException 商品 ID 格式无效时返回 404
     */
    @DeleteMapping("/bag/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFromBag(Principal account, @PathVariable String id) {
        shopping.removeFromBag(account.getName(), objectId(id).toHexString());
    }

    /**
     * 在新增收藏或加袋前确认商品仍在目录中。
     * @param id 待检查的商品 ID
     * @return 用于写入 MySQL 明细的小写十六进制商品 ID
     * @throws ResponseStatusException ID 格式无效或商品不存在时返回 404
     */
    private String requireProduct(String id) {
        ObjectId productId = objectId(id);
        if (!products.exists(productId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return productId.toHexString();
    }

    /**
     * 将前端传入的商品 ID 转为 MongoDB 主键。
     * @param id URL 路径中的商品 ID
     * @return 解析后的 ObjectId
     * @throws ResponseStatusException ID 格式无效时返回 404
     */
    private ObjectId objectId(String id) {
        if (!ObjectId.isValid(id)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return new ObjectId(id);
    }
}
