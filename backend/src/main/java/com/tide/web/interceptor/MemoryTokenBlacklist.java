package com.tide.web.interceptor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存令牌黑名单（<b>仅本机开发</b>）。
 *
 * <p><b>安全缺陷必须写明，不能含糊</b>：进程重启后黑名单清空，
 * 已被登出的令牌会重新生效，直到其自身过期（Access Token 最长 2 小时）。
 * 这在内网开发机上可接受，在公网环境是真实漏洞。
 *
 * <p>同时，多实例部署下各实例黑名单互不可见，登出只对签发该令牌的实例生效。
 *
 * <p>启用方式：{@code tide.cache.store=memory}
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "tide.cache.store", havingValue = "memory")
public class MemoryTokenBlacklist implements TokenBlacklist {

    /**
     * jti -> 过期时间戳（毫秒）。
     *
     * <p>存过期时间而不是存 "1" 再靠定时器清理：读完即判断，
     * 过期条目在被查询时顺带移除，不需要额外的清理线程。
     */
    private final Map<String, Long> blacklist = new ConcurrentHashMap<>();

    /** userId -> 失效时间点（epoch 秒） */
    private final Map<Long, Long> userInvalidBefore = new ConcurrentHashMap<>();

    public MemoryTokenBlacklist() {
        log.warn("令牌黑名单使用内存实现：重启后已登出的令牌会重新生效（最长 2 小时）。"
                + "这仅适用于本机开发，生产必须配置 tide.cache.store=redis");
    }

    @Override
    public void blacklist(String jti, long remainingSeconds) {
        if (jti == null || remainingSeconds <= 0) {
            return;
        }
        blacklist.put(jti, System.currentTimeMillis() + remainingSeconds * 1000);
    }

    @Override
    public boolean isBlacklisted(String jti) {
        if (jti == null) {
            return false;
        }
        Long expireAt = blacklist.get(jti);
        if (expireAt == null) {
            return false;
        }
        if (expireAt < System.currentTimeMillis()) {
            // 令牌本身已过期，黑名单无需再记
            blacklist.remove(jti);
            return false;
        }
        return true;
    }

    @Override
    public void invalidateUserBefore(Long userId, long epochMilli) {
        if (userId == null) {
            return;
        }
        // TTL 与 Redis 实现保持一致：2 小时后在途令牌已自然过期
        userInvalidBefore.put(userId, epochMilli);
    }

    @Override
    public long invalidBefore(Long userId) {
        return userId == null ? 0L : userInvalidBefore.getOrDefault(userId, 0L);
    }
}
