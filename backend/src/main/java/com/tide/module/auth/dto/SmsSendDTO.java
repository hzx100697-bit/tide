package com.tide.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 发送验证码入参。
 *
 * <p>{@code scene} 决定这个码能用来做什么。分开是必要的：
 * 若注册与找回密码共用同一种码，那么为了找回密码而收到的验证码，
 * 可以被拿去注册一个新账号——场景混用会让验证码的用途失控。
 */
@Data
public class SmsSendDTO {

    @NotBlank(message = "请输入手机号")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "请输入正确的 11 位手机号")
    private String phone;

    /**
     * 场景：REGISTER / LOGIN / RESET。
     *
     * <p>默认 REGISTER，因为当前只有注册用到。不传时按注册处理，
     * 比直接报错更省事——调用方少一个必填字段，而这个默认值不会带来歧义。
     */
    @Pattern(regexp = "^(REGISTER|LOGIN|RESET)?$", message = "场景参数不合法")
    private String scene;
}
