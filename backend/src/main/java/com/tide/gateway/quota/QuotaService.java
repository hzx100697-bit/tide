package com.tide.gateway.quota;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 配额限流（7.6 节，对齐 NFR-S8）。
 *
 * <p><b>本类只放规则，不放存储</b>：窗口大小、超限提示、TTL 计算都在这里；
 * 原子判断与递增交给 {@link QuotaStore}。
 * 这样换存储（Redis / 内存）不需要改一行规则代码。
 *
 * <p><b>双层窗口的道理</b>：日窗口管预算，小时窗口防瞬时刷。
 * 只设日上限 → 用户可 1 分钟打满 60 次，瞬时成本与并发失控；
 * 只设小时上限 → 一天可滚到 480 次，等于没有预算。
 *
 * <p>扣除时机在<b>请求发往模型之前</b>：失败请求同样消耗厂商侧资源，
 * 若成功后才扣，用户可用失败请求免费刷。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotaService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyyMMddHH");

    private final QuotaStore store;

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
     * @throws BizException 日窗口或小时窗口任一超限
     */
    public void tryConsume(Long userId, boolean vip) {
        WindowKeys keys = keys(userId);
        int dLimit = vip ? dailyVip : dailyFree;
        int hLimit = vip ? hourlyVip : hourlyFree;

        int r = store.tryConsume(keys.day, keys.hour, dLimit, hLimit, keys.dayTtl, keys.hourTtl);

        if (r == -1) {
            String tip = vip
                    ? String.format("今日 %d 次已用完，明日 00:00 重置", dLimit)
                    : String.format("今日 %d 次已用完，明日 00:00 重置；开通会员可提升至 %d 次", dLimit, dailyVip);
            throw BizException.of(ErrorCode.QUOTA_DAILY_EXCEEDED, tip);
        }
        if (r == -2) {
            long minutes = Math.max(1, keys.hourTtl / 60);
            throw BizException.of(ErrorCode.QUOTA_HOURLY_EXCEEDED,
                    String.format("当前小时已满，请 %d 分钟后再试", minutes));
        }
    }

    /** 查询余量，供前端顶部提示条与 AI 页使用 */
    public QuotaSnapshot snapshot(Long userId, boolean vip) {
        WindowKeys keys = keys(userId);
        int dLimit = vip ? dailyVip : dailyFree;
        int hLimit = vip ? hourlyVip : hourlyFree;

        int dUsed = store.used(keys.day);
        int hUsed = store.used(keys.hour);

        long minutesToNextHour = Math.max(1, keys.hourTtl / 60);
        return new QuotaSnapshot(
                Math.max(0, dLimit - dUsed), dLimit,
                Math.max(0, hLimit - hUsed), hLimit,
                minutesToNextHour,
                vip);
    }

    /** 请求未产出内容时退还（超时、熔断、参数错误），避免用户白扣 */
    public void refund(Long userId, boolean vip) {
        WindowKeys keys = keys(userId);
        store.refund(keys.day, keys.hour);
    }

    /**
     * 计算窗口键与 TTL。
     *
     * <p>TTL 比窗口多留 buffer，让过期动作远离 00:00 边界——
     * 否则可能出现「上一秒刚写入、下一秒正好跨天被清零」，
     * 或反过来「昨天的计数残留到今天的第一个请求」。
     */
    private WindowKeys keys(Long userId) {
        ZoneId zone = ZoneId.of(resetZone);
        LocalDateTime now = LocalDateTime.now(zone);

        String dayKey = "quota:d:" + userId + ":" + now.format(DAY);
        String hourKey = "quota:h:" + userId + ":" + now.format(HOUR);

        long toMidnight = ChronoUnit.SECONDS.between(now, now.toLocalDate().plusDays(1).atStartOfDay());
        long toNextHour = ChronoUnit.SECONDS.between(now, now.truncatedTo(ChronoUnit.HOURS).plusHours(1));

        return new WindowKeys(dayKey, hourKey,
                toMidnight + ttlBufferMin * 60L,
                toNextHour + ttlBufferMin * 60L);
    }

    private record WindowKeys(String day, String hour, long dayTtl, long hourTtl) {
    }

    public record QuotaSnapshot(int dailyRemaining, int dailyLimit,
                                int hourlyRemaining, int hourlyLimit,
                                long minutesToNextHour, boolean vip) {
    }
}
