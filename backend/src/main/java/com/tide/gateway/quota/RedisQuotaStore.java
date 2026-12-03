package com.tide.gateway.quota;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Redis 配额存储（生产用）。
 *
 * <p><b>为什么必须是 Lua</b>：如果先 GET 判断再 INCR，两个并发请求会同时读到余量 1，
 * 都判定通过、都执行 INCR，最终用掉 2 次。把判断、递增、超限回退合成一次原子执行，
 * Redis 单线程模型保证脚本内不会被其他命令插入。
 *
 * <p>有效期只在「本次是该窗口第一次计数」时设置（{@code if d == 1 then EXPIRE}），
 * 避免每次请求都刷新 TTL 导致计数永不过期。
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tide.cache.store", havingValue = "redis", matchIfMissing = true)
public class RedisQuotaStore implements QuotaStore {

    private static final String LUA_TRY_CONSUME = """
            local daily = KEYS[1]
            local hourly = KEYS[2]
            local dLimit = tonumber(ARGV[1])
            local hLimit = tonumber(ARGV[2])
            local dTtl = tonumber(ARGV[3])
            local hTtl = tonumber(ARGV[4])

            local d = tonumber(redis.call('GET', daily) or '0')
            if d >= dLimit then
              return -1
            end
            local h = tonumber(redis.call('GET', hourly) or '0')
            if h >= hLimit then
              return -2
            end

            d = redis.call('INCR', daily)
            if d == 1 then redis.call('EXPIRE', daily, dTtl) end
            h = redis.call('INCR', hourly)
            if h == 1 then redis.call('EXPIRE', hourly, hTtl) end
            return 1
            """;

    private final StringRedisTemplate redis;

    @Override
    public int tryConsume(String dayKey, String hourKey,
                          int dayLimit, int hourLimit,
                          long dayTtlSeconds, long hourTtlSeconds) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(LUA_TRY_CONSUME, Long.class);
        Long r = redis.execute(script, List.of(dayKey, hourKey),
                String.valueOf(dayLimit), String.valueOf(hourLimit),
                String.valueOf(dayTtlSeconds), String.valueOf(hourTtlSeconds));
        return r == null ? -1 : r.intValue();
    }

    @Override
    public int used(String key) {
        String v = redis.opsForValue().get(key);
        if (v == null) {
            return 0;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public void refund(String dayKey, String hourKey) {
        // 退还也应在脚本里做，避免减到负数；这里用简单递减 + 调用方保证不重复退
        redis.opsForValue().decrement(dayKey);
        redis.opsForValue().decrement(hourKey);
    }
}
