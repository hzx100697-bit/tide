package com.tide.web.handler;

import com.tide.common.exception.BizException;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局异常处理（5.3 节）。
 *
 * <p>四类异常分流。只有 BizException 的 message 可直接展示——
 * 因为它是开发者主动写好的人话；其余统一给固定文案 + TraceId，
 * 堆栈只进日志，避免把类名与行号泄露给前端。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiResponse<Void>> handleBiz(BizException e) {
        log.warn("业务异常 code={} msg={}", e.getErrorCode().getCode(), e.getMessage());
        return ResponseEntity.status(e.getErrorCode().getStatus())
                .body(ApiResponse.fail(e.getErrorCode().getCode(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValid(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }

        /*
          message 里带上具体原因，而不是固定写「参数校验失败」。

          原因：前端请求拦截器只读 message 来弹提示，字段级信息在 data 里
          它根本不去取。结果是用户看到「参数校验失败」五个字，
          完全不知道是密码太短、手机号格式错还是验证码没填——
          这种提示等于没说。字段明细仍放在 data 里，
          需要精细化展示的调用方（如表单逐项标红）照样能取到。
        */
        String detail = fields.values().stream()
                .filter(v -> v != null && !v.isBlank())
                .distinct()
                .reduce((a, b) -> a + "；" + b)
                .orElse("参数校验失败");

        ApiResponse<Map<String, String>> body = ApiResponse.fail(
                ErrorCode.VALIDATION_FAILED.getCode(), detail);
        body.setData(fields);
        return ResponseEntity.badRequest().body(body);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoHandlerFoundException e) {
        return ResponseEntity.status(ErrorCode.NOT_FOUND.getStatus())
                .body(ApiResponse.fail(ErrorCode.NOT_FOUND));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        // 兜底：记录完整堆栈，但响应只给固定文案 + TraceId
        log.error("未预期异常", e);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getStatus())
                .body(ApiResponse.fail(ErrorCode.INTERNAL_ERROR));
    }
}
