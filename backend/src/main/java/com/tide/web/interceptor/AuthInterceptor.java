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
    private final TokenBlacklist blacklistService;

    /**
     * 无需登录即可访问的公开路径前缀。
     *
     * <p>加入 {@code /api/v1/self-help-index} 的理由值得说明：
     * 它是 AI 故障时的<b>降级路径</b>，而登录态同样会失效。
     * 若降级路径本身要求登录，就会出现「AI 挂了、token 也过期了，用户什么都用不了」——
     * 降级路径不能依赖可能失效的东西。该接口只返回静态公共知识（情绪词、认知扭曲、练习入口），
     * 不含任何用户数据，匿名开放无数据风险。
     */
    private static final Set<String> PUBLIC_PREFIX = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/token",
            "/api/v1/auth/password/forgot", "/api/v1/auth/guest",
            // FR-07 监护人不是本系统用户，确认链接必须匿名可打开
            "/api/v1/consents/guardian/confirm",
            // 发送验证码必须在注册之前就能调，此时还没有登录态
            "/api/v1/auth/sms",
            "/api/v1/vip/plans", "/api/v1/vip/features",
            "/api/v1/themes", "/api/v1/wallpapers",
            "/api/v1/self-help-index",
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

        Long uid = claims.get("uid", Number.class).longValue();
        // FR-05/51/08：改密、找回、注销后，该用户此前签发的令牌全部失效；
        // 比签发时间点而不是布尔标记，改密后新登录的令牌才能正常使用。
        // 优先取毫秒声明 iatMs：标准 iat 只有秒精度，同秒签发会被漏掉。
        long invalidBefore = blacklistService.invalidBefore(uid);
        if (invalidBefore > 0) {
            Number ms = claims.get("iatMs", Number.class);
            long issuedMillis;
            if (ms != null) {
                issuedMillis = ms.longValue();
            } else {
                // 兼容本次改动之前签发的令牌（只有 iat，秒精度）
                java.util.Date issuedAt = claims.getIssuedAt();
                issuedMillis = issuedAt == null ? 0 : issuedAt.getTime();
            }
            if (issuedMillis < invalidBefore) {
                return reject(resp, ErrorCode.UNAUTHORIZED);
            }
        }

        UserContext ctx = new UserContext();
        ctx.setUserId(uid);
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
