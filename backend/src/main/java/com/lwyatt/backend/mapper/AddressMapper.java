package com.lwyatt.backend.mapper;

import com.lwyatt.backend.model.DeliveryAddress;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

import static com.lwyatt.backend.mapper.AccountMapper.ACCOUNT_ID;

/** 按登录名限定地址的归属，并提供切换首选地址时需要的行锁与更新操作。 */
public interface AddressMapper {
    /** 将地址查询限定为登录名对应的账号。 */
    String OWNED = " FROM mall_address WHERE account_id = " + ACCOUNT_ID;
    /** 按收货地址记录的组件顺序取出完整地址。 */
    String SELECT_ADDRESS = "SELECT id, recipient, phone, region, detail, preferred" + OWNED;

    /**
     * 读取一个账号的地址簿。
     * @param username 地址所属账号的登录名
     * @return 按自增编号降序排列的地址列表
     */
    @Select(SELECT_ADDRESS + " ORDER BY id DESC")
    List<DeliveryAddress> list(String username);

    /**
     * 读取结算页默认使用的首选地址。
     * @param username 地址所属账号的登录名
     * @return 标记为首选的地址，未设置时为 {@code null}
     */
    @Select(SELECT_ADDRESS + " AND preferred = TRUE LIMIT 1")
    DeliveryAddress preferred(String username);

    /**
     * 在指定账号的地址簿中按编号查找。
     * @param username 地址所属账号的登录名
     * @param id 待查地址的数据库编号
     * @return 匹配的地址，未匹配时为 {@code null}
     */
    @Select(SELECT_ADDRESS + " AND id = #{id}")
    DeliveryAddress find(String username, long id);

    /**
     * 在当前事务中锁住账号行，让首次新增、切换首选和删除首选按顺序执行。
     * @param username 需要修改地址簿的账号登录名
     * @return 被锁定的账号主键，账号不存在时为 {@code null}
     */
    @Select("SELECT id FROM mall_account WHERE username = #{username} FOR UPDATE")
    Long lockOwner(String username);

    /**
     * 检查账号是否已有地址，供创建接口确定新地址的首选标记。
     * @param username 地址所属账号的登录名
     * @return 已有至少一条地址时为 {@code true}
     */
    @Select("SELECT EXISTS(SELECT 1" + OWNED + ")")
    boolean hasAddresses(String username);

    /**
     * 写入收货信息，使用调用方在持有账号行锁时确定的首选标记。
     * @param username 新地址所属账号的登录名
     * @param address 要保存的收货人、电话、地区和详细地址
     * @param preferred 新地址是否设为首选
     */
    @Insert("INSERT INTO mall_address (account_id, recipient, phone, region, detail, preferred) VALUES ("
            + ACCOUNT_ID + ", #{address.recipient}, #{address.phone}, #{address.region}, #{address.detail}, #{preferred})")
    void insert(String username, DeliveryAddress address, boolean preferred);

    /**
     * 使用当前数据库连接最近生成的自增编号回读地址，创建接口在插入的同一事务中调用。
     * @param username 刚刚新增地址的账号登录名
     * @return 本次插入的完整地址，没有匹配记录时为 {@code null}
     */
    @Select(SELECT_ADDRESS + " AND id = LAST_INSERT_ID()")
    DeliveryAddress justCreated(String username);

    /**
     * 切换首选地址时清除账号原有的首选标记。
     * @param username 正在切换首选地址的账号登录名
     */
    @Update("UPDATE mall_address SET preferred = FALSE WHERE account_id = " + ACCOUNT_ID + " AND preferred = TRUE")
    void clearPreferred(String username);

    /**
     * 为该账号下的指定地址写入首选标记。
     * @param username 地址所属账号的登录名
     * @param id 新首选地址的编号
     */
    @Update("UPDATE mall_address SET preferred = TRUE WHERE account_id = " + ACCOUNT_ID + " AND id = #{id}")
    void setPreferred(String username, long id);

    /**
     * 删除首选地址后，将剩余地址中编号最小的一条设为首选。
     * @param username 被删除地址所属账号的登录名
     */
    @Update("UPDATE mall_address SET preferred = TRUE WHERE account_id = " + ACCOUNT_ID + " ORDER BY id LIMIT 1")
    void preferFirstRemaining(String username);

    /**
     * 用表单值替换一条地址的收货信息。
     * @param username 地址所属账号的登录名
     * @param id 要更新的地址编号
     * @param address 包含新收货人、电话、地区和详细地址的表单
     * @return SQL 更新计数，控制器用零行识别未找到的地址
     */
    @Update("UPDATE mall_address SET recipient = #{address.recipient}, phone = #{address.phone}, "
            + "region = #{address.region}, detail = #{address.detail} WHERE account_id = " + ACCOUNT_ID + " AND id = #{id}")
    int update(String username, long id, DeliveryAddress address);

    /**
     * 从指定账号的地址簿中移除一条地址。
     * @param username 地址所属账号的登录名
     * @param id 要删除的地址编号
     */
    @Delete("DELETE FROM mall_address WHERE account_id = " + ACCOUNT_ID + " AND id = #{id}")
    void delete(String username, long id);
}
