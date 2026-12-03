package com.tide.gateway.quota;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 配额限流（7.6 节，对齐 NFR-S8）。
 *
 * <p>双层窗口：<b>日窗口管预算，小时窗口防瞬时刷</b>。
 * 只设日上限 → 用户可 1 分钟打满 60 次，瞬时成本与并发失控；
 * 只设小时上限 → 一天可滚到 480 次，等于没有预算。
 *
 * <p><b>必须先 INCR 再判断，不能先 GET 再 INCR</b>：
 * 后者在并发下两个请求会同时读到余量 1，都扣成功变成 -1。
 * 用 Lua 把「判断 + 递增 + 超限回退」合成一次原子执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotaService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyyMMddHH");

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

    @Value("${quota.daily.free:60}")
    private int dailyFree;
    @Value("${quota.daily.vip:200}")
    private int dailyVip;
    @Value("${quota.hourly.free:30}")
    private int hourlyFree;
    @Value("${quota.hourly.vip:60}")
    private int hourlyVip;
    @Value("${quota.daily.ttl-buffer-min:5}")
    private int ttlBufferMin;
    @Value("${quota.reset-zone:Asia/Shanghai}")
    private String resetZone;

    /**
     * 尝试消耗一次配额。
     *
     * <p>在<b>请求发往模型之前</b>扣减：失败请求同样消耗厂商侧资源，
     * 若成功后才扣，用户可用失败请求免费刷。
     *
     * @throws BizException 日窗口或小时窗口任一超限
     */
    public void tryConsume(Long userId, boolean vip) {
        ZoneId zone = ZoneId.of(resetZone);
        LocalDateTime now = LocalDateTime.now(zone);
        String dayKey = "quota:d:" + userId + ":" + now.format(DAY);
        String hourKey = "quota:h:" + userId + ":" + now.format(HOUR);

        int dLimit = vip ? dailyVip : dailyFree;
        int hLimit = vip ? hourlyVip : hourlyFree;

        // TTL 比窗口多留 buffer，让过期动作远离 00:00 边界，避免计数被提前清零或残留
        long toMidnight = ChronoUnit.SECONDS.between(now, now.toLocalDate().plusDays(1).atStartOfDay());
        long toNextHour = ChronoUnit.SECONDS.between(now, now.truncatedTo(ChronoUnit.HOURS).plusHours(1));
        long dTtl = toMidnight + ttlBufferMin * 60L;
        long hTtl = toNextHour + ttlBufferMin * 60L;

        DefaultRedisScript<Long> script = new DefaultRedisScript<>(LUA_TRY_CONSUME, Long.class);
        Long r = redis.execute(script, List.of(dayKey, hourKey),
                String.valueOf(dLimit), String.valueOf(hLimit),
                String.valueOf(dTtl), String.valueOf(hTtl));

        if (r == null) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "配额服务异常");
        }
        if (r == -1L) {
            String tip = vip
                    ? String.format("今日 %d 次已用完，明日 00:00 重置", dLimit)
                    : String.format("今日 %d 次已用完，明日 00:00 重置；开通会员可提升至 %d 次", dLimit, dailyVip);
            throw BizException.of(ErrorCode.QUOTA_DAILY_EXCEEDED, tip);
        }
        if (r == -2L) {
            long minutes = Math.max(1, toNextHour / 60);
            throw BizException.of(ErrorCode.QUOTA_HOURLY_EXCEEDED,
                    String.format("当前小时已满，请 %d 分钟后再试", minutes));
        }
    }

    /** 查询余量，供前端顶部提示条与 AI 页使用 */
    public QuotaSnapshot snapshot(Long userId, boolean vip) {
        ZoneId zone = ZoneId.of(resetZone);
        LocalDateTime now = LocalDateTime.now(zone);
        String dayKey = "quota:d:" + userId + ":" + now.format(DAY);
        String hourKey = "quota:h:" + userId + ":" + now.format(HOUR);

        int dUsed = parseInt(redis.opsForValue().get(dayKey));
        int hUsed = parseInt(redis.opsForValue().get(hourKey));
        int dLimit = vip ? dailyVip : dailyFree;
        int hLimit = vip ? hourlyVip : hourlyFree;

        long toNextHour = ChronoUnit.SECONDS.between(now, now.truncatedTo(ChronoUnit.HOURS).plusHours(1));
        return new QuotaSnapshot(
                Math.max(0, dLimit - dUsed), dLimit,
                Math.max(0, hLimit - hUsed), hLimit,
                Math.max(1, toNextHour / 60),
                vip);
    }

    /** 请求未发出即失败时退还（如连接超时），避免用户白扣 */
    public void refund(Long userId, boolean vip) {
        ZoneId zone = ZoneId.of(resetZone);
        LocalDateTime now = LocalDateTime.now(zone);
        String dayKey = "quota:d:" + userId + ":" + now.format(DAY);
        String hourKey = "quota:h:" + userId + ":" + now.format(HOUR);
        redis.opsForValue().decrement(dayKey);
        redis.opsForValue().decrement(hourKey);
    }

    private int parseInt(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public record QuotaSnapshot(int dailyRemaining, int dailyLimit,
                                int hourlyRemaining, int hourlyLimit,
                                long minutesToNextHour, boolean vip) {
    }
}
