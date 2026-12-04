package com.tide.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * JWT 签发与校验（8.2 节）。
 *
 * <p>载荷只放 userId / role / ageGroup / jti / exp。
 * <b>JWT 的载荷只是 Base64 编码，不是加密</b>，任何人拿到都能解码，
 * 因此手机号、真实姓名、身份证号、内容原文一律不得放入。
 */
@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.access.expire-minutes:120}")
    private long accessExpireMinutes;

    @Value("${jwt.algorithm:HS256}")
    private String algorithm;

    private SecretKey key;

    @PostConstruct
    public void init() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("jwt.secret 长度不足 32 字节，存在被暴力破解风险");
        }
        if (!"HS256".equalsIgnoreCase(algorithm)) {
            throw new IllegalStateException("仅支持 HS256，当前配置：" + algorithm);
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    /** 签发 Access Token */
    public String issueAccessToken(Long userId, String role, String ageGroup, boolean vip, String jti) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + accessExpireMinutes * 60_000);
        Map<String, Object> claims = new HashMap<>();
        claims.put("uid", userId);
        claims.put("role", role);
        claims.put("ageGroup", ageGroup);
        claims.put("vip", vip);
        claims.put("jti", jti);
        /*
         * iatMs：毫秒级签发时间，仅用于「改密后旧令牌失效」的精确比较。
         * 标准 iat 只有秒精度，若改密与签发落在同一秒，iat == 失效时间点，
         * `iat < 失效点` 判不出来，令牌就活下来了——这不是理论问题，
         * 快速连续操作（自动化测试、连续点击）就会撞上。
         */
        claims.put("iatMs", now.getTime());
        return Jwts.builder()
                .claims(claims)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * 解析并验签。
     *
     * <p><b>必须固定算法</b>：若按令牌头部的 alg 动态选择，
     * 攻击者可把头部改成 {@code none} 并去掉签名，构造出「合法」令牌。
     */
    public Claims parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public long getAccessExpireMinutes() {
        return accessExpireMinutes;
    }
}
