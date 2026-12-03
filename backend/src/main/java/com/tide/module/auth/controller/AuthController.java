package com.tide.module.auth.controller;

import com.tide.common.context.UserContext;
import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.util.JwtUtil;
import com.tide.module.auth.dto.LoginDTO;
import com.tide.module.auth.dto.RegisterDTO;
import com.tide.module.auth.dto.SmsSendDTO;
import com.tide.module.auth.service.AuthService;
import com.tide.module.auth.service.SmsCodeService;
import com.tide.module.auth.vo.LoginVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口（附录 A.2）。
 *
 * <p>Controller 只做三件事：收参、触发格式校验、调一个 Service 方法、包统一响应。
 * 不写业务规则、不调 Mapper、不开事务。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SmsCodeService smsCodeService;
    private final JwtUtil jwtUtil;

    @PostMapping("/register")
    public ApiResponse<LoginVO> register(@Valid @RequestBody RegisterDTO dto) {
        return ApiResponse.ok(authService.register(dto));
    }

    /**
     * 发送注册验证码（FR-03 第 ⑤ 步）。
     *
     * <p>返回体里的 {@code devCode} <b>只在开发模式出现</b>。
     * 没有真实短信通道时，如果不把码回显出来，开发者根本无法完成注册；
     * 生产模式 {@code tide.sms.echo-code=false}，该字段恒为 null，
     * 前端也不该依赖它渲染任何东西。
     */
    @PostMapping("/sms")
    public ApiResponse<SmsSendResult> sendSms(@Valid @RequestBody SmsSendDTO dto) {
        String scene = (dto.getScene() == null || dto.getScene().isBlank())
                ? "REGISTER" : dto.getScene();
        String devCode = smsCodeService.send(dto.getPhone(), scene);
        return ApiResponse.ok(new SmsSendResult(devCode != null, devCode));
    }

    /**
     * 验证码发送结果。
     *
     * @param devEcho 是否为开发模式（前端据此提示「验证码已打印到后端控制台」）
     * @param devCode 开发模式下的验证码明文，生产恒为 null
     */
    public record SmsSendResult(boolean devEcho, String devCode) {
    }

    @PostMapping("/login")
    public ApiResponse<LoginVO> login(@Valid @RequestBody LoginDTO dto) {
        return ApiResponse.ok(authService.login(dto));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        UserContext ctx = UserContextHolder.get();
        if (ctx != null && ctx.getJti() != null) {
            // TTL 取剩余有效期，令牌过期后无需再占黑名单
            authService.logout(ctx.getJti(), jwtUtil.getAccessExpireMinutes() * 60);
        }
        return ApiResponse.ok();
    }
}
