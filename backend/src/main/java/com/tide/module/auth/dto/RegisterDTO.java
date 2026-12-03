package com.tide.module.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 注册入参（FR-03）。
 *
 * <p>字段顺序与需求书的七步流程一致：
 * 用户名 → 密码 → 确认密码 → 手机号 → 验证码。
 * 确认密码<b>不传给后端</b>——它的唯一作用是在前端拦住打错字，
 * 传过来只会让后端多一个需要维护的字段，且无法证明用户「真的看了」。
 *
 * <p>校验分层：格式与长度在本类（Bean Validation），
 * 密码强度与验证码正确性在 Service——前者要查弱密码库与用户名，
 * 后者要查库，都不适合放在注解里。
 */
@Data
public class RegisterDTO {

    /**
     * 用户名：需求书原文「4~20 字符，支持中英文数字下划线」。
     *
     * <p>用 {@code \u4e00-\u9fa5} 表示中日韩统一表意文字的基本区（常用汉字）。
     * 没有用 {@code \w}：它在 Java 里只匹配 ASCII，会把中文挡在外面。
     *
     * <p>「不含敏感词」这一条<b>未实现</b>——需要一份词库，
     * 而词库属于运营资产、且需持续更新，不适合硬编码进代码。
     * 这一点写进 README 的已知限制，不假装已满足。
     */
    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_\\u4e00-\\u9fa5]{4,20}$",
            message = "用户名须为 4~20 位，可用中英文、数字、下划线")
    private String username;

    @NotBlank(message = "密码不能为空")
    @Size(min = 8, max = 20, message = "密码长度应为 8~20 位")
    private String password;

    /**
     * 手机号，需求书 V2.0 明确改为<b>必填</b>。
     *
     * <p>V1.0 曾设计为不采集，V2.0 推翻了那个决定：
     * 没有手机号就无法做实名认证、无法找回密码、无法绑定支付。
     * 因此这里从「可选」改为 {@code @NotBlank}。
     */
    @NotBlank(message = "请输入手机号")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "请输入正确的 11 位手机号")
    private String phone;

    /**
     * 短信验证码，6 位数字（FR-03 第 ⑤ 步）。
     *
     * <p>必填。允许为空会让「不填验证码也能注册」，等于验证码形同虚设。
     */
    @NotBlank(message = "请输入验证码")
    @Pattern(regexp = "^\\d{6}$", message = "验证码为 6 位数字")
    private String code;

    @Size(max = 32, message = "昵称过长")
    private String nickname;
}
