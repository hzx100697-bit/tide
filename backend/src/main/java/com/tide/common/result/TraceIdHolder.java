package com.tide.common.result;

/** 请求追踪号容器。由 TraceIdFilter 在最外层写入，统一响应与日志共同读取。 */
public final class TraceIdHolder {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceIdHolder() {
    }

    public static void set(String traceId) {
        HOLDER.set(traceId);
    }

    public static String get() {
        return HOLDER.get();
    }

    /** 必须由 Filter 在 finally 中调用，否则线程池复用会串号 */
    public static void clear() {
        HOLDER.remove();
    }
}
