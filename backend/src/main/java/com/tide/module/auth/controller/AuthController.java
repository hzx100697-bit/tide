package com.tide.module.auth.controller;

import com.tide.common.context.UserContext;
import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.util.JwtUtil;
import com.tide.module.auth.dto.LoginDTO;
import com.tide.module.auth.dto.RegisterDTO;
import com.tide.module.auth.service.AuthService;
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
    private final JwtUtil jwtUtil;

    @PostMapping("/register")
    public ApiResponse<LoginVO> register(@Valid @RequestBody RegisterDTO dto) {
        return ApiResponse.ok(authService.register(dto));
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
