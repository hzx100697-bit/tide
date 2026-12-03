package com.tide.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 密码编码器。
 *
 * <p>用 BCrypt 而非 MD5/SHA256：内置盐、工作因子可调、故意慢。
 * 正常登录一次哈希约 100ms 用户无感；
 * 攻击者离线爆破成本则被放大几个数量级（8.4 节）。
 */
@Configuration
public class SecurityBeanConfig {

    @org.springframework.beans.factory.annotation.Value("${security.password.bcrypt-cost:10}")
    private int bcryptCost;

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(bcryptCost);
    }
}
