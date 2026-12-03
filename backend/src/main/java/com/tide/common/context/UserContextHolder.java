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
}
