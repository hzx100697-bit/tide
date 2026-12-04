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
    /** 用户级失效时间点：value 是 epoch 秒，key 的 TTL 固定 2 小时 */
    private static final String USER_PREFIX = "jwt:invalid-before:";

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

    @Override
    public void invalidateUserBefore(Long userId, long epochMilli) {
        if (userId == null || epochMilli <= 0) {
            return;
        }
        redis.opsForValue().set(USER_PREFIX + userId, String.valueOf(epochMilli),
                2, TimeUnit.HOURS);
    }

    @Override
    public long invalidBefore(Long userId) {
        if (userId == null) {
            return 0L;
        }
        String v = redis.opsForValue().get(USER_PREFIX + userId);
        if (v == null) {
            return 0L;
        }
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
