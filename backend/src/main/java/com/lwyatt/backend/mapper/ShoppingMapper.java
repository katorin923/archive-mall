package com.lwyatt.backend.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 通过 MyBatis 读写 MySQL 中的收藏和购物袋明细。每条记录由账号 ID 和商品 ID 共同确定。 */
public interface ShoppingMapper {
    /** 根据会话用户名查找账号主键的 SQL 子查询，供下面的读写语句复用。 */
    String ACCOUNT_ID = AccountMapper.ACCOUNT_ID;

    /**
     * 取出指定账号收藏的商品 ID。
     * @param username 会话中的用户名
     * @return 按收藏时间降序排列的 ID，时间相同时按商品 ID 排序
     */
    @Select("SELECT product_id FROM mall_favorite WHERE account_id = " + ACCOUNT_ID
            + " ORDER BY created_at DESC, product_id")
    List<String> favorites(String username);

    /**
     * 写入一条收藏。账号与商品的联合主键保证重复请求保留原记录及其收藏时间。
     * @param username 会话中的用户名
     * @param productId 要收藏的商品 ID
     */
    @Insert("INSERT INTO mall_favorite (account_id, product_id) VALUES (" + ACCOUNT_ID + ", #{productId})"
            + " ON DUPLICATE KEY UPDATE product_id = #{productId}")
    void saveFavorite(String username, String productId);

    /**
     * 删除指定账号对一件商品的收藏。
     * @param username 会话中的用户名
     * @param productId 要取消收藏的商品 ID
     */
    @Delete("DELETE FROM mall_favorite WHERE account_id = " + ACCOUNT_ID + " AND product_id = #{productId}")
    void removeFavorite(String username, String productId);

    /**
     * 购物袋里一种商品的数量记录。
     * @param productId MongoDB 商品 ObjectId 的 24 位十六进制表示
     * @param quantity 该账号已加入购物袋的这款商品的总件数
     */
    record BagItem(String productId, int quantity) {}

    /**
     * 查询指定账号购物袋里的商品和件数。
     * @param username 会话中的用户名
     * @return 按商品 ID 排序的明细，购物袋为空时返回空列表
     */
    @Select("SELECT product_id AS productId, quantity FROM mall_bag_item WHERE account_id = " + ACCOUNT_ID
            + " ORDER BY product_id")
    List<BagItem> bag(String username);

    /**
     * 用一条 SQL 完成加袋。记录不存在时插入 1 件，已存在时在数据库内把数量加 1。
     * @param username 会话中的用户名
     * @param productId 要增加一件的商品 ID
     */
    @Insert("INSERT INTO mall_bag_item (account_id, product_id, quantity) VALUES (" + ACCOUNT_ID + ", #{productId}, 1)"
            + " ON DUPLICATE KEY UPDATE quantity = quantity + 1")
    void addToBag(String username, String productId);

    /**
     * 覆写已有购物袋明细的件数。
     * @param username 会话中的用户名
     * @param productId 要修改件数的商品 ID
     * @param quantity 更新后的总件数
     * @return SQL 更新计数，控制器用零行识别缺失的明细
     */
    @Update("UPDATE mall_bag_item SET quantity = #{quantity} WHERE account_id = " + ACCOUNT_ID
            + " AND product_id = #{productId}")
    int updateBagQuantity(String username, String productId, int quantity);

    /**
     * 从当前账号的购物袋中删除指定商品。
     * @param username 会话中的用户名
     * @param productId 要移出购物袋的商品 ID
     */
    @Delete("DELETE FROM mall_bag_item WHERE account_id = " + ACCOUNT_ID + " AND product_id = #{productId}")
    void removeFromBag(String username, String productId);
}
