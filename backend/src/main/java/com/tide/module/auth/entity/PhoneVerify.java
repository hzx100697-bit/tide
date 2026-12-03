package com.tide.module.auth.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 短信验证码，对应 {@code phone_verify} 表（V1 已建）。
 *
 * <p><b>只存哈希不存明文</b>。验证码只有 6 位数字，全量也就 100 万种，
 * 理论上能被穷举——但存哈希的作用不是防穷举，而是防「数据库被读走后
 * 直接拿到有效验证码去登录别人的号」。配合 5 分钟有效期与 5 次错误上限，
 * 拿哈希反推的成本远高于等它过期。
 *
 * <p>哈希不用 BCrypt：验证码是短时效凭证，BCrypt 的慢（设计上每次几百毫秒）
 * 在这里是纯负担，而它防的「离线爆破」被 5 分钟窗口天然堵住了。
 * 这里用带盐的 SHA-256 即可。
 */
@Data
public class PhoneVerify {

    private Long id;

    /** 加密存储的手机号（与 user.phone 一致） */
    private String phone;

    /** SHA-256(salt + code)，不存明文 */
    private String codeHash;

    /** 场景：REGISTER / LOGIN / RESET。不同场景的码不能混用 */
    private String scene;

    /** 0 未使用，1 已使用。用过即作废，防止一码多用 */
    private Integer used;

    private LocalDateTime expireAt;
    private LocalDateTime createdAt;
}
