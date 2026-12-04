package com.tide.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 登录入参。校验只做格式（非空、长度），业务判断在 Service。 */
@Data
public class LoginDTO {

    @NotBlank(message = "账号不能为空")
    @Size(max = 64, message = "账号长度不能超过 64")
    private String account;

    @Size(min = 6, max = 64, message = "密码长度应为 6~64")
    private String password;

    /**
     * FR-02：手机号 + 验证码登录时为 6 位数字；密码登录时留空。
     *
     * <p>密码与验证码二选一，因此两者都不加 {@code @NotBlank}。
     * 「至少提供一种」是跨字段规则，注解表达不了，由 Service 判断。
     */
    @jakarta.validation.constraints.Pattern(regexp = "^$|^\\d{6}$", message = "验证码为 6 位数字")
    private String code;
}
