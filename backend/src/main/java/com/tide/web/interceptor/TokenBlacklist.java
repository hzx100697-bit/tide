package com.tide.web.interceptor;

/**
 * JWT 黑名单存储（8.2 节）。
 *
 * <p>JWT 无状态的代价是「签发后无法主动作废」。用黑名单弥补：
 * 登出、改密码、异常登录时把 jti 写入，TTL 取该令牌的剩余有效期——
 * 令牌过期后即便在黑名单里也无效，长期保留只会白占内存。
 *
 * <p>与 {@code QuotaStore} 同样的取舍：抽成接口是为了让开发环境在没有 Redis 时也能跑。
 * 但黑名单的<b>内存实现有明确的安全缺陷</b>：进程重启即丢失，
 * 已被登出的令牌会重新生效，直到其自然过期（最长 2 小时）。
 * 因此内存实现只允许在开发环境使用。
 */
public interface TokenBlacklist {

    void blacklist(String jti, long remainingSeconds);

    boolean isBlacklisted(String jti);
}
