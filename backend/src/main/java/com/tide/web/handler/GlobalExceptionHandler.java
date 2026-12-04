package com.tide.web.handler;

import com.tide.common.exception.BizException;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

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

    /**
     * 参数非法（非 Bean Validation 路径）。
     *
     * <p>例如色彩混合算法里「最多 4 个颜色」这类由业务代码主动抛出的
     * {@link IllegalArgumentException}。不单独处理的话会落到下面的兜底分支，
     * 变成「服务暂时不可用」——用户明明是自己选了 5 个色块，
     * 却被告知「服务器坏了」，只会反复重试。
     *
     * <p>这里之所以直接透出 message：这类异常是我们自己写的、
     * 面向用户的中文提示（「最多混合 4 种颜色」），不是数据库或框架抛的原始英文。
     */
    /**
     * 请求本身不成立：缺必填参数、路径参数类型不对、请求体不是合法 JSON。
     *
     * <p>这四种异常由 Spring 在进入 Controller 之前抛出，不属于「服务坏了」。
     * 不单独接住的话会落到兜底分支返回 500，前端会把「我少传了一个参数」
     * 读成「后端挂了」，然后去做无意义的重试。
     *
     * <p>这类是客户端问题，直接返回 400 + 具体缺什么。
     */
    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MissingPathVariableException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception e) {
        String msg;
        if (e instanceof MissingServletRequestParameterException m) {
            msg = "缺少必填参数：" + m.getParameterName();
        } else if (e instanceof MethodArgumentTypeMismatchException t) {
            msg = "参数格式不正确：" + t.getName();
        } else if (e instanceof HttpMessageNotReadableException) {
            msg = "请求体格式不正确，应为合法 JSON";
        } else {
            msg = "请求参数缺失";
        }
        log.warn("请求参数错误：{}", msg);
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.VALIDATION_FAILED.getCode(), msg));
    }

    /**
     * 路径不存在。
     *
     * <p>Spring 6.1 起，静态资源也没命中时抛的是 {@link NoResourceFoundException}，
     * 不是老的 {@link NoHandlerFoundException}。不接住它就会掉进兜底分支变成 500——
     * 前端把「接口名写错了」读成「后端挂了」，排查方向直接跑偏。
     *
     * <p>顺带说明：未登录访问不存在的路径会先被拦截器挡成 401，这是有意的——
     * 不在未认证状态下告诉调用方哪些路径存在。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException e) {
        log.debug("路径不存在：{}", e.getResourcePath());
        return ResponseEntity.status(ErrorCode.NOT_FOUND.getStatus())
                .body(ApiResponse.fail(ErrorCode.NOT_FOUND));
    }

    /**
     * 请求方法不支持（例如把只允许 POST 的接口用 GET 调）。
     *
     * <p>必须单独接住：不接的话会落到兜底分支变成 500。冒烟与联调时
     * 「方法写错」和「服务崩了」在日志里长得完全不一样，但在前端看来都是红色，
     * 很容易把排查方向带到数据库或线程池上去。
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        log.warn("请求方法不支持：{}，支持 {}", e.getMethod(), e.getSupportedHttpMethods());
        return ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.getStatus())
                .body(ApiResponse.fail(ErrorCode.METHOD_NOT_ALLOWED));
    }

    /** Content-Type 不支持，例如把 JSON 接口当表单提交。 */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaType(HttpMediaTypeNotSupportedException e) {
        log.warn("请求格式不支持：{}", e.getContentType());
        return ResponseEntity.status(ErrorCode.UNSUPPORTED_MEDIA_TYPE.getStatus())
                .body(ApiResponse.fail(ErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }

    /**
     * 上传文件超过大小限制。
     *
     * <p>这是 FR-14 附件上传最容易踩的一类失败：Tomcat 在读完请求头就把连接断了，
     * 异常不一定走到 Controller，所以必须在全局接住，否则前端只看到连接被重置。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleTooLarge(MaxUploadSizeExceededException e) {
        log.warn("上传文件过大：{}", e.getMessage());
        return ResponseEntity.status(ErrorCode.PAYLOAD_TOO_LARGE.getStatus())
                .body(ApiResponse.fail(ErrorCode.PAYLOAD_TOO_LARGE));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException e) {        log.warn("参数非法：{}", e.getMessage());
        String msg = (e.getMessage() == null || e.getMessage().isBlank())
                ? "参数不合法" : e.getMessage();
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.VALIDATION_FAILED.getCode(), msg));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        // 兜底：记录完整堆栈，但响应只给固定文案 + TraceId
        log.error("未预期异常", e);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getStatus())
                .body(ApiResponse.fail(ErrorCode.INTERNAL_ERROR));
    }
}
