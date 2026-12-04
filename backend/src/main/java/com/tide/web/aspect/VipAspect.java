package com.tide.web.aspect;

import com.tide.common.context.UserContextHolder;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.membership.service.VipQueryService;
import com.tide.web.annotation.RequireVip;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

/**
 * 会员权益切面（FR-65）。
 *
 * <p>实时查库判定，不用 JWT 里的 {@code vip} 快照：
 * 会员可能刚下单、刚到期，而令牌有效期两小时。
 * 用快照会出现「已经付钱还用不了」或「已到期还能用」两种错误，
 * 都是一次查询就能避免的。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class VipAspect {

    private final VipQueryService vipQueryService;

    @Before("@annotation(requireVip)")
    public void check(JoinPoint joinPoint, RequireVip requireVip) {
        Long userId = UserContextHolder.requireUserId();
        if (!vipQueryService.isVip(userId)) {
            String feature = requireVip.value().isBlank() ? "该功能" : requireVip.value();
            log.info("权益校验未通过 userId={} feature={}", userId, feature);
            throw BizException.of(ErrorCode.VIP_REQUIRED,
                    "「" + feature + "」需要会员权益。你的数据不会被删除，开通后可继续使用。");
        }
    }
}
