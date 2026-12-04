package com.tide.module.auth.util;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 短信单 IP 每日上限（FR-03：单 IP 每日 20 条）。
 *
 * <p>与手机号维度的限流是两道不同的闸：手机号限流防「一个人被轰炸」，
 * IP 限流防「一台机器刷大量不同号码」。只做前者，攻击者换号即可继续发。
 *
 * <p>内存实现，按日期分桶；跨天自动归零。多实例下每个实例各算 20 条，
 * 这一点在 README 的已知限制里写明。
 */
@Component
public class SmsIpLimiter {

    private static final int DAILY_LIMIT = 20;

    private record Bucket(LocalDate date, AtomicInteger count) {
    }

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /** @return true 表示允许发送；false 表示已超当日上限 */
    public boolean tryAcquire(String ip) {
        String key = ip == null || ip.isBlank() ? "unknown" : ip;
        LocalDate today = LocalDate.now();
        Bucket b = buckets.compute(key, (k, old) ->
                old == null || !old.date().equals(today)
                        ? new Bucket(today, new AtomicInteger(0)) : old);
        return b.count().incrementAndGet() <= DAILY_LIMIT;
    }

    public int remaining(String ip) {
        String key = ip == null || ip.isBlank() ? "unknown" : ip;
        Bucket b = buckets.get(key);
        if (b == null || !b.date().equals(LocalDate.now())) {
            return DAILY_LIMIT;
        }
        return Math.max(0, DAILY_LIMIT - b.count().get());
    }
}
