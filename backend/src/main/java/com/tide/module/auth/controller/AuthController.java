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
import com.tide.module.auth.util.SmsIpLimiter;
import jakarta.servlet.http.HttpServletRequest;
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
    private final SmsIpLimiter smsIpLimiter;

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
    public ApiResponse<SmsSendResult> sendSms(@Valid @RequestBody SmsSendDTO dto,
                                              HttpServletRequest req) {
        // FR-03：单 IP 每日 20 条。与手机号维度限流叠加，防换号刷
        String ip = req.getHeader("X-Forwarded-For") == null
                ? req.getRemoteAddr() : req.getHeader("X-Forwarded-For").split(",")[0].trim();
        if (!smsIpLimiter.tryAcquire(ip)) {
            throw com.tide.common.exception.BizException.of(
                    com.tide.common.result.ErrorCode.VALIDATION_FAILED,
                    "该网络今日发送次数已达上限（20 条），请明天再试");
        }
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

    /**
     * FR-06 游客体验模式。
     *
     * <p><b>刻意不签发令牌</b>：需求书规定游客数据只存在浏览器内存、不写后端数据库。
     * 如果发一个 token，就必然会有接口把它写进库，游客数据就「意外落库」了。
     * 因此这里只返回能力清单，前端据此决定哪些按钮可点、点保存时弹登录引导。
     */
    @PostMapping("/guest")
    public ApiResponse<GuestCapability> guest() {
        return ApiResponse.ok(new GuestCapability(
                "GUEST",
                true,
                java.util.List.of("心情选择与色彩混合预览", "七栏思维记录填写（仅本会话）",
                        "量表答题与即时得分", "SOS 呼吸练习", "自助索引面板"),
                java.util.List.of("保存任何记录", "查看历史", "AI 对话与分析", "数据导出"),
                "登录后即可保存这条记录，并查看你的情绪变化趋势"));
    }

    /**
     * @param canSave 恒为 false：游客不落库
     */
    public record GuestCapability(String mode, boolean canSave, java.util.List<String> allowed,
                                  java.util.List<String> denied, String loginPrompt) {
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
