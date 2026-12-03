package com.tide.common.result;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 错误码枚举（附录 A.13）。
 *
 * <p>只有 {@link BizException} 携带的 message 可直接展示给用户；
 * 其余异常一律返回固定文案 + TraceId，堆栈只进日志。
 */
@Getter
public enum ErrorCode {

    OK("OK", "成功", HttpStatus.OK),

    VALIDATION_FAILED("VALIDATION_FAILED", "参数校验失败", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED("UNAUTHORIZED", "未登录或登录已失效", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED("TOKEN_EXPIRED", "登录已过期，请重新登录", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("FORBIDDEN", "无权访问该资源", HttpStatus.FORBIDDEN),
    NOT_FOUND("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND),
    CONFLICT("CONFLICT", "数据已被修改，请刷新后重试", HttpStatus.CONFLICT),
    INTERNAL_ERROR("INTERNAL_ERROR", "服务暂时不可用，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR),

    QUOTA_DAILY_EXCEEDED("QUOTA_DAILY_EXCEEDED", "今日 AI 次数已用完", HttpStatus.TOO_MANY_REQUESTS),
    QUOTA_HOURLY_EXCEEDED("QUOTA_HOURLY_EXCEEDED", "当前小时次数已满", HttpStatus.TOO_MANY_REQUESTS),

    VIP_REQUIRED("VIP_REQUIRED", "该功能需要会员权益", HttpStatus.FORBIDDEN),
    AGE_RESTRICTED("AGE_RESTRICTED", "当前年龄分组不可使用该功能", HttpStatus.FORBIDDEN),
    VERIFY_REQUIRED("VERIFY_REQUIRED", "请先完成实名认证", HttpStatus.FORBIDDEN),
    TIME_RESTRICTED("TIME_RESTRICTED", "当前时段不可使用", HttpStatus.FORBIDDEN),

    AI_TIMEOUT("AI_TIMEOUT", "AI 响应超时，可稍后重试", HttpStatus.SERVICE_UNAVAILABLE),
    AI_UNAVAILABLE("AI_UNAVAILABLE", "AI 服务维护中", HttpStatus.SERVICE_UNAVAILABLE),
    CONTENT_BLOCKED("CONTENT_BLOCKED", "该内容不符合安全规范", HttpStatus.BAD_REQUEST),

    ORDER_STATE_INVALID("ORDER_STATE_INVALID", "订单状态已变更", HttpStatus.CONFLICT),
    DUPLICATE_RECORD("DUPLICATE_RECORD", "该日期已有记录", HttpStatus.CONFLICT);

    /** 业务码 */
    private final String code;
    /** 默认提示 */
    private final String message;
    /** 对应 HTTP 状态 */
    private final HttpStatus status;

    ErrorCode(String code, String message, HttpStatus status) {
        this.code = code;
        this.message = message;
        this.status = status;
    }
}
