package com.tide.web.interceptor;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * JWT 黑名单（8.2 节）。
 *
 * <p>JWT 无状态的代价是「签发后无法主动作废」。用黑名单弥补：
 * 登出、改密码、异常登录时把 jti 写入，TTL 取该令牌的剩余有效期——
 * 令牌过期后即便在黑名单里也无效，长期保留只会白占内存。
 */
@Service
@RequiredArgsConstructor
public class TokenBlacklistService {

    private static final String PREFIX = "jwt:blacklist:";

    private final StringRedisTemplate redis;

    public void blacklist(String jti, long remainingSeconds) {
        if (jti == null || remainingSeconds <= 0) {
            return;
        }
        redis.opsForValue().set(PREFIX + jti, "1", remainingSeconds, TimeUnit.SECONDS);
    }

    public boolean isBlacklisted(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(PREFIX + jti));
    }
}
