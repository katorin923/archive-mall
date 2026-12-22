package com.lwyatt.backend.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.session.data.redis.autoconfigure.SessionDataRedisProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.session.web.http.HeaderHttpSessionIdResolver;
import org.springframework.stereotype.Component;

import java.util.List;

/** Spring Session 保存会话后，先保护对应的 Redis 键，再签发新的会话 ID。 */
@Component
public class ProtectedSessionIdResolver extends HeaderHttpSessionIdResolver {
    /** 将会话键标记为禁止因内存压力被淘汰，其过期时间仍由 Spring Session 管理。 */
    private static final RedisScript<Long> PROTECT = RedisScript.of(
            "return redis.call('BLESS', 'SET', KEYS[1], 'NO-EVICT')", Long.class);
    /** 使用和 Spring Session 相同的 Redis 执行保护脚本。 */
    private final StringRedisTemplate redis;
    /** 由命名空间和 {@code :sessions:} 组成的前缀，后接会话 ID。 */
    private final String sessionKeyPrefix;

    /**
     * 使用 {@code X-Auth-Token} 传递会话 ID，并按 Spring Session 配置定位会话键。
     * @param redis 执行会话键保护命令的 Redis 客户端
     * @param properties 包含会话键命名空间的 Spring Session 配置
     */
    public ProtectedSessionIdResolver(StringRedisTemplate redis, SessionDataRedisProperties properties) {
        super("X-Auth-Token");
        this.redis = redis;
        this.sessionKeyPrefix = properties.getNamespace().trim() + ":sessions:";
    }

    /**
     * 为已保存的会话设置 Redis 淘汰保护，命令成功后才将会话 ID 写入响应头。
     * @param request 触发会话签发的 HTTP 请求
     * @param response 接收 {@code X-Auth-Token} 响应头的 HTTP 响应
     * @param sessionId Spring Session 已为本次会话分配的 ID
     */
    @Override
    public void setSessionId(HttpServletRequest request, HttpServletResponse response, String sessionId) {
        // BLESS 对已保护的键返回 0，对不存在的键报错。失败时不会把无保护的 ID 发给客户端。
        redis.execute(PROTECT, List.of(sessionKeyPrefix + sessionId));
        super.setSessionId(request, response, sessionId);
    }
}
