package com.tide.gateway.quota;

/**
 * 配额存储（7.6 节，对齐 NFR-S8）。
 *
 * <p>抽成接口的直接原因：配额的本质是「原子计数 + 过期」，Redis 是最合适的载体；
 * 但开发环境不一定装了 Redis，而缺少 Redis 不该让整个应用起不来。
 * 因此把存储与规则分开——<b>规则（窗口大小、超限提示、TTL 计算）在调用方，
 * 存储只负责原子判断与递增</b>。
 *
 * <p>两套实现的差别必须说清楚，不能假装它们等价：
 * <ul>
 *   <li>{@code redis}：Lua 脚本原子执行，多实例共享计数。<b>生产必须用这个</b>；</li>
 *   <li>{@code memory}：单机 {@code AtomicInteger}，<b>多实例下计数不共享</b>，
 *       重启即清零。仅供本机开发与演示。</li>
 * </ul>
 *
 * <p>用哪个由 {@code tide.cache.store} 决定，见 {@link QuotaService} 上的条件装配。
 */
public interface QuotaStore {

    /**
     * 尝试消耗一次配额。
     *
     * <p>必须原子：判断「是否超限」与「递增」不能分成两步，
     * 否则并发下两个请求会同时读到余量 1，都扣成功变成 -1。
     *
     * @return 1 成功；-1 日窗口超限；-2 小时窗口超限
     */
    int tryConsume(String dayKey, String hourKey,
                   int dayLimit, int hourLimit,
                   long dayTtlSeconds, long hourTtlSeconds);

    /** 当前已用量；键不存在返回 0 */
    int used(String key);

    /** 退还一次（请求未产出内容时调用，避免用户白扣） */
    void refund(String dayKey, String hourKey);
}
