package com.tide.module.membership.service;

import com.tide.module.membership.mapper.VipMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 会员权益查询（10.3 节）。
 *
 * <p><b>按有效期实时判定，不依赖定时任务</b>。
 * 定时任务可能延迟、失败、或在滚动发布期间短暂缺席；若权益只由任务翻转，
 * 会出现「已过期仍享受权益」或「已付款但权益未开」两类事故。
 * 用 {@code end_at} 直接比较是最简单也最不会错的方式。
 *
 * <p>代价是每次要查一次库。若要在高并发下优化，正确做法是给 userId 加
 * 短 TTL（如 60 秒）的本地缓存 + 支付成功时主动失效，
 * <b>而不是把 TTL 拉长</b>——后者会让「刚续费却没生效」的用户投诉无解。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VipQueryService {

    private final VipMapper vipMapper;

    public boolean isVip(Long userId) {
        if (userId == null) {
            return false;
        }
        return vipMapper.countActive(userId) > 0;
    }
}
