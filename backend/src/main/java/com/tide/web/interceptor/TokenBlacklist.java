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

    /**
     * 让该用户在 {@code epochMilli} 之前签发的令牌全部失效（FR-05/51/08）。
     *
     * <p>改密码、找回密码、注销都要求「其它设备被踢下线」。只拉黑当前 jti 做不到——
     * 攻击者手里是另一个 jti，照样能用。
     *
     * <p>为什么记「失效时间点」而不是布尔标记：布尔标记会把改密后新登录的令牌一起挡住，
     * 用户改完密码反而登不进来，直到标记过期。记录时间点后，拦截器比较令牌的签发毫秒，
     * 旧令牌（iat 更早）拒绝、新令牌（iat 更晚）放行，语义才是对的。
     *
     * <p>TTL 取 Access Token 最长存活时间（2 小时）：此后在途旧令牌自然过期，
     * 这个时间点也就没有保留的必要。
     */
    void invalidateUserBefore(Long userId, long epochMilli);

    /** @return 失效时间点（epoch 毫秒）；0 表示该用户没有失效要求 */
    long invalidBefore(Long userId);
}
