package com.tide.common.context;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;

/**
 * 身份上下文容器。
 *
 * <p><b>必须在请求结束时 clear()</b>：Tomcat 线程池会复用线程，
 * 上一个请求的 userId 若残留，下一个请求会带着别人的身份跑完全程。
 * 这个缺陷不报错、难测出，是最隐蔽的越权来源（见 9.6 节）。
 */
public final class UserContextHolder {

    private static final ThreadLocal<UserContext> HOLDER = new ThreadLocal<>();

    private UserContextHolder() {
    }

    public static void set(UserContext ctx) {
        HOLDER.set(ctx);
    }

    public static UserContext get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /** 取当前用户 id；未登录直接抛 401，避免各处判空 */
    public static Long requireUserId() {
        UserContext ctx = HOLDER.get();
        if (ctx == null || ctx.getUserId() == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        return ctx.getUserId();
    }

    public static boolean isVip() {
        UserContext ctx = HOLDER.get();
        return ctx != null && Boolean.TRUE.equals(ctx.getVip());
    }

    /**
     * 取当前用户的年龄分组（UNDER14 / 14_17 / 18_24 / 25_PLUS / UNKNOWN）。
     *
     * <p>未登录或未填时返回 {@code UNKNOWN}，不抛异常：
     * 年龄分组只用于「按年龄过滤量表」和「未成年人额外提示」这两件事，
     * 它不该成为拦住请求的理由。真正的鉴权由 {@link #requireUserId()} 负责。
     *
     * <p>为什么不给整个 {@link UserContext}：调用方一旦能拿到整个上下文，
     * 就会开始读 jti、role 这些它不该关心的字段，最后耦合回拦截器的实现细节。
     * 按需给最小信息，是防止这种扩散最省事的办法。
     */
    public static String ageGroup() {
        UserContext ctx = HOLDER.get();
        return ctx == null || ctx.getAgeGroup() == null ? "UNKNOWN" : ctx.getAgeGroup();
    }
}
