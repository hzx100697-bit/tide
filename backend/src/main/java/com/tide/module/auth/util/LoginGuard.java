package com.tide.module.auth.util;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败计数与临时锁定（FR-01：连续 5 次失败锁 15 分钟）。
 *
 * <p><b>为什么用内存而不是数据库</b>：这是一次纯粹的防暴力破解措施，
 * 计数器丢失的后果只是「攻击者多试几次」，不影响数据正确性。
 * 为它加一张表、每次登录多一次写库，代价与收益不成比例。
 *
 * <p><b>已知局限（必须写明）</b>：
 * <ul>
 *   <li>多实例部署时各实例独立计数，实际可尝试次数 = 5 × 实例数；</li>
 *   <li>进程重启后计数清零。</li>
 * </ul>
 * 生产环境应换成 Redis INCR + EXPIRE，本项目的 Redis 部署是可选的，
 * 因此这里保留内存实现，并在 README 的已知限制中列出。
 */
@Component
public class LoginGuard {

    private static final int MAX_FAILS = 5;
    private static final long LOCK_MILLIS = 15 * 60 * 1000L;

    private record FailState(int count, long lockedUntil) {
    }

    private final Map<String, FailState> state = new ConcurrentHashMap<>();

    /** @return 剩余锁定分钟数；0 表示未锁定 */
    public long lockedMinutes(String account) {
        FailState s = state.get(normalize(account));
        if (s == null) {
            return 0;
        }
        long left = s.lockedUntil() - System.currentTimeMillis();
        if (left <= 0) {
            // 锁定期已过，顺手清零：不清的话下一次失败会直接又锁 15 分钟
            state.remove(normalize(account));
            return 0;
        }
        return Math.max(1, (left + 59_999) / 60_000);
    }

    public void onFail(String account) {
        String key = normalize(account);
        FailState s = state.get(key);
        int count = s == null ? 1 : s.count() + 1;
        state.put(key, new FailState(count,
                count >= MAX_FAILS ? System.currentTimeMillis() + LOCK_MILLIS : 0));
    }

    public void onSuccess(String account) {
        state.remove(normalize(account));
    }

    /** 账号大小写不敏感：攻击者不会因为换个大小写就获得额外 5 次机会 */
    private String normalize(String account) {
        return account == null ? "" : account.trim().toLowerCase();
    }
}
