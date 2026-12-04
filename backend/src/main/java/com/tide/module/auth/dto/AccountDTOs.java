package com.tide.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 账号安全相关入参（FR-04/05/07/08/51）。集中放一个文件，避免为每个小接口建一个类。 */
public final class AccountDTOs {

    private AccountDTOs() {
    }

    /** FR-04 实名认证：只收姓名 + 身份证，手机号取自登录态 */
    public record VerifyRequest(
            @NotBlank(message = "请填写真实姓名")
            @Pattern(regexp = "^[\\u4e00-\\u9fa5·]{2,20}$", message = "姓名应为 2~20 位中文")
            String realName,
            @NotBlank(message = "请填写身份证号")
            @Pattern(regexp = "^\\d{17}[\\dXx]$", message = "身份证号应为 18 位")
            String idCard) {
    }

    /** FR-05 短信找回密码 */
    public record ForgotRequest(
            @NotBlank @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确") String phone,
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "验证码为 6 位数字") String code,
            @NotBlank @Size(min = 8, max = 20, message = "密码长度应为 8~20") String newPassword,
            @NotBlank String confirmPassword) {
    }

    /** FR-51 修改密码：旧密码 + 短信验证码，缺一不可 */
    public record ChangePasswordRequest(
            @NotBlank(message = "请输入当前密码") String oldPassword,
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "验证码为 6 位数字") String code,
            @NotBlank @Size(min = 8, max = 20, message = "密码长度应为 8~20") String newPassword,
            @NotBlank String confirmPassword) {
    }

    /** FR-07 知情同意；未成年必须带监护人手机号 */
    public record ConsentRequest(
            @NotBlank String type,
            String version,
            String guardianName,
            String guardianPhone) {
    }

    /** FR-08 注销：要求输入 DELETE 作为二次确认，防误触 */
    public record DeletionRequest(String reason, @NotBlank String confirm) {
    }
}
