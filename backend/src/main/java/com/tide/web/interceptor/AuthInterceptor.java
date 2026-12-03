package com.tide.web.interceptor;

import com.tide.common.context.UserContext;
import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.ErrorCode;
import com.tide.common.util.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 认证拦截器（5.1 节第 3 层，Spring MVC）。
 *
 * <p>职责边界：解析 JWT、写 ThreadLocal、校验登录态。
 * <b>看不到方法参数与返回值</b>——所以归属校验、权益校验不能放这里。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final TokenBlacklistService blacklistService;

    /** 无需登录即可访问的公开路径前缀 */
    private static final Set<String> PUBLIC_PREFIX = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/token",
            "/api/v1/auth/password/forgot", "/api/v1/auth/guest",
            "/api/v1/vip/plans", "/api/v1/vip/features",
            "/api/v1/themes", "/api/v1/wallpapers",
            "/actuator", "/error"
    );

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) throws Exception {
        String path = req.getRequestURI();
        if (isPublic(path)) {
            return true;
        }

        String header = req.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return reject(resp, ErrorCode.UNAUTHORIZED);
        }
        String token = header.substring(7);

        Claims claims;
        try {
            claims = jwtUtil.parse(token);
        } catch (ExpiredJwtException e) {
            return reject(resp, ErrorCode.TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("JWT 校验失败: {}", e.getMessage());
            return reject(resp, ErrorCode.UNAUTHORIZED);
        }

        String jti = claims.get("jti", String.class);
        if (jti != null && blacklistService.isBlacklisted(jti)) {
            return reject(resp, ErrorCode.UNAUTHORIZED);
        }

        UserContext ctx = new UserContext();
        ctx.setUserId(claims.get("uid", Number.class).longValue());
        ctx.setRole(claims.get("role", String.class));
        ctx.setAgeGroup(claims.get("ageGroup", String.class));
        ctx.setVip(Boolean.TRUE.equals(claims.get("vip", Boolean.class)));
        ctx.setJti(jti);
        UserContextHolder.set(ctx);
        return true;
    }

    /**
     * 请求结束必须清理。
     * Tomcat 线程池复用线程，不清理会把上一个请求的 userId 带给下一个请求（9.6 节）。
     */
    @Override
    public void afterCompletion(HttpServletRequest req, HttpServletResponse resp, Object handler, Exception ex) {
        UserContextHolder.clear();
    }

    private boolean isPublic(String path) {
        return PUBLIC_PREFIX.stream().anyMatch(path::startsWith);
    }

    private boolean reject(HttpServletResponse resp, ErrorCode ec) throws Exception {
        resp.setStatus(ec.getStatus().value());
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.getWriter().write(objectMapper.writeValueAsString(ApiResponse.fail(ec)));
        return false;
    }
}
