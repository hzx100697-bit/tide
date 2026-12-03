package com.tide.gateway.quota;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 内存配额存储（<b>仅本机开发</b>）。
 *
 * <p>存在的唯一理由是：开发机没装 Redis 时，不该因为配额组件起不来而整个应用无法启动。
 *
 * <p><b>它与 Redis 实现不等价，差异必须明确</b>：
 * <ul>
 *   <li>单实例有效。<b>多实例部署下每个实例各记一份，等于配额上限被乘以实例数</b>；</li>
 *   <li>进程重启计数清零，用户可以靠重启刷新配额；</li>
 *   <li>用 {@code AtomicInteger} 而不是 {@code int}：并发下自增仍需原子性。
 *       这里的近似与 Redis 的 Lua 差距在于「判断+递增」跨了两个原子操作，
 *       极端并发下可能多放行一两次——对开发环境可接受，对生产不可接受。</li>
 * </ul>
 *
 * <p>启用方式：{@code tide.cache.store=memory}
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "tide.cache.store", havingValue = "memory")
public class MemoryQuotaStore implements QuotaStore {

    /**
     * key -> 计数。
     *
     * <p>不做主动过期清理：开发场景数据量极小，而「按 key 里的日期字符串换 key」
     * 已经保证了日窗口/小时窗口切窗时自然换到新 key，旧 key 只是占一点内存。
     * 若要在开发环境也做过期，加一个定时清理即可，但不值得为它增加复杂度。
     */
    private final Map<String, AtomicInteger> counters = new ConcurrentHashMap<>();

    public MemoryQuotaStore() {
        log.warn("配额存储使用内存实现：多实例不共享计数、重启清零。"
                + "这仅适用于本机开发，生产必须配置 tide.cache.store=redis");
    }

    @Override
    public int tryConsume(String dayKey, String hourKey,
                          int dayLimit, int hourLimit,
                          long dayTtlSeconds, long hourTtlSeconds) {
        AtomicInteger day = counters.computeIfAbsent(dayKey, k -> new AtomicInteger());
        if (day.get() >= dayLimit) {
            return -1;
        }
        AtomicInteger hour = counters.computeIfAbsent(hourKey, k -> new AtomicInteger());
        if (hour.get() >= hourLimit) {
            return -2;
        }
        day.incrementAndGet();
        hour.incrementAndGet();
        return 1;
    }

    @Override
    public int used(String key) {
        AtomicInteger c = counters.get(key);
        return c == null ? 0 : c.get();
    }

    @Override
    public void refund(String dayKey, String hourKey) {
        // 不低于 0：用户可能连续重试，若退成负数会让后续判断失真
        AtomicInteger day = counters.get(dayKey);
        if (day != null && day.get() > 0) {
            day.decrementAndGet();
        }
        AtomicInteger hour = counters.get(hourKey);
        if (hour != null && hour.get() > 0) {
            hour.decrementAndGet();
        }
    }
}
