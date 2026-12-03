package com.tide.common.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 统一响应体（5.3 节）。
 *
 * <p>所有接口返回同一外壳，前端只需判断 {@code code}。
 * {@code traceId} 与日志中的 TraceId 一致，便于按号对账。
 */
@Data
@JsonInclude(JsonInclude.Include.ALWAYS)
public class ApiResponse<T> {

    /** 业务码，OK 表示成功 */
    private String code;

    /** 面向用户的提示，必须可读，不得是堆栈或英文异常名 */
    private String message;

    /** 业务数据，失败时为 null */
    private T data;

    /** 本次请求追踪号 */
    private String traceId;

    private ApiResponse(String code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = TraceIdHolder.get();
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>("OK", "成功", data);
    }

    public static <T> ApiResponse<T> ok() {
        return new ApiResponse<>("OK", "成功", null);
    }

    public static <T> ApiResponse<T> fail(ErrorCode ec) {
        return new ApiResponse<>(ec.getCode(), ec.getMessage(), null);
    }

    public static <T> ApiResponse<T> fail(ErrorCode ec, String message) {
        return new ApiResponse<>(ec.getCode(), message, null);
    }

    public static <T> ApiResponse<T> fail(String code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
