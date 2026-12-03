package com.tide.web.interceptor;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/** Redis 令牌黑名单（生产用）。多实例共享，重启不丢。 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tide.cache.store", havingValue = "redis", matchIfMissing = true)
public class RedisTokenBlacklist implements TokenBlacklist {

    private static final String PREFIX = "jwt:blacklist:";

    private final StringRedisTemplate redis;

    @Override
    public void blacklist(String jti, long remainingSeconds) {
        if (jti == null || remainingSeconds <= 0) {
            return;
        }
        redis.opsForValue().set(PREFIX + jti, "1", remainingSeconds, TimeUnit.SECONDS);
    }

    @Override
    public boolean isBlacklisted(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(PREFIX + jti));
    }
}
