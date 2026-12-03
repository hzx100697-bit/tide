package com.tide.module.auth.service;

/**
 * 短信验证码服务（FR-03 第 ⑤ 步）。
 *
 * <p>四条规则全部来自需求书，缺一条都能被利用：
 * <ul>
 *   <li>6 位数字，5 分钟有效——太短用户来不及收，太长等于长期有效凭证</li>
 *   <li>60 秒重发间隔——不做的话每秒能发一条，短信费用瞬间失控</li>
 *   <li>单号码每日上限——防单个号码被反复轰炸</li>
 *   <li>一码一用——用过立即作废，否则同一个码在 5 分钟内可反复登录</li>
 * </ul>
 */
public interface SmsCodeService {

    /**
     * 发送验证码。
     *
     * @return 开发模式下回显的验证码；生产模式返回 null（不回显）
     */
    String send(String phone, String scene);

    /**
     * 校验验证码，成功则把它标记为已使用。
     *
     * <p>校验与标记必须在同一个动作里完成，不能先校验再另调一次标记——
     * 中间的空隙足够让第二个请求用同一个码通过校验。
     *
     * @return 校验失败时的原因；null 表示通过
     */
    String verify(String phone, String scene, String code);
}
