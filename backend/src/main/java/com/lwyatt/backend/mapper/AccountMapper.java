package com.lwyatt.backend.mapper;

import org.apache.ibatis.annotations.*;
import java.util.List;

public interface AccountMapper {
    String ACCOUNT_ID = "(SELECT id FROM mall_account WHERE username = #{username})";
    String PROFILE = "id, username, role, enabled, display_name AS displayName, session_version AS sessionVersion";

    record Profile(long id, String username, String role, boolean enabled, String displayName, long sessionVersion) {
        public String label() { return displayName == null || displayName.isBlank() ? username : displayName; }
    }

    // 同一次读取得到哈希与版本，避免旧密码在并发重置后获得新版本的会话。
    record Login(long id, String username, String role, boolean enabled, long sessionVersion, String hash) {}

    @Select("SELECT id, username, role, enabled, session_version, password_hash FROM mall_account WHERE username=#{username}")
    Login login(String username);

    @Select("SELECT " + PROFILE + " FROM mall_account WHERE username=#{username}")
    Profile profile(String username);

    @Insert("INSERT INTO mall_account (username, password_hash, bound_phone, role) VALUES (#{username}, #{hash}, #{phone}, 'customer')")
    void insert(@Param("username") String username, @Param("hash") String hash, @Param("phone") String phone);

    @Update("""
            UPDATE mall_account SET password_hash=#{hash}, session_version=session_version+1
            WHERE id=#{actor.id} AND role='customer' AND enabled=TRUE AND session_version=#{actor.sessionVersion}
            """)
    int changeCustomerPassword(@Param("actor") Profile actor, @Param("hash") String hash);

    @Insert("INSERT INTO mall_account (username,password_hash,role,display_name) VALUES (#{username},#{hash},'stocker',#{name})")
    void insertStocker(@Param("username") String username, @Param("hash") String hash, @Param("name") String name);

    record Stocker(long id, String username, String displayName, boolean enabled) {}

    @Select("SELECT id, username, display_name, enabled FROM mall_account WHERE role='stocker' ORDER BY id DESC")
    List<Stocker> stockers();

    @Update("UPDATE mall_account SET password_hash=#{hash}, session_version=session_version+1 WHERE id=#{id} AND role='stocker' AND enabled=TRUE")
    int reset(@Param("id") long id, @Param("hash") String hash);

    @Update("UPDATE mall_account SET enabled=FALSE, session_version=session_version+1 WHERE id=#{id} AND role='stocker' AND enabled=TRUE")
    int disable(long id);
}
