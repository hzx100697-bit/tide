package com.tide.common.exception;

import com.tide.common.result.ErrorCode;
import lombok.Getter;

/**
 * 业务异常（5.3 节）。
 *
 * <p>约定：业务异常一律继承 RuntimeException。
 * Spring 的 {@code @Transactional} 默认只对 RuntimeException 回滚，
 * 若继承受检异常而不显式写 rollbackFor，会出现「报错了但数据已改」的隐蔽缺陷。
 */
@Getter
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public static BizException of(ErrorCode ec) {
        return new BizException(ec);
    }

    public static BizException of(ErrorCode ec, String msg) {
        return new BizException(ec, msg);
    }
}
