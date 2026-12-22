package com.lwyatt.backend.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

@Service
public class RegistrationCodes {
    private static final String PREFIX = "mall:register:code:";
    private static final Duration TTL = Duration.ofMinutes(1);
    // 只有匹配时才删除，避免并发注册重复使用同一个码，或误删刚重发的新码。
    private static final RedisScript<Long> CONSUME = RedisScript.of("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final SecureRandom random = new SecureRandom();
    private final StringRedisTemplate redis;

    public RegistrationCodes(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public static boolean validPhone(String phone) {
        return phone != null && phone.matches("1[3-9][0-9]{9}");
    }

    public String issue(String phone) {
        String code = Integer.toString(random.nextInt(100000, 1000000));
        redis.opsForValue().set(PREFIX + phone, code, TTL);
        return code;
    }

    public boolean consume(String phone, String code) {
        if (code == null || !code.matches("[0-9]{6}")) return false;
        return Long.valueOf(1).equals(redis.execute(CONSUME, List.of(PREFIX + phone), code));
    }
}
