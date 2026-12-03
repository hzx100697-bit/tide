package com.tide.module.membership.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 会员权益查询（10.3 节）。
 *
 * <p>骨架阶段返回 false。实现时按 {@code vip_membership} 的起止时间实时判定，
 * <b>不依赖定时任务</b>：任务可能延迟或失败，若只靠它，到期后用户仍享受权益。
 */
@Slf4j
@Service
public class VipQueryService {

    public boolean isVip(Long userId) {
        // TODO 接入 vip_membership 表按有效期实时判定
        return false;
    }
}
