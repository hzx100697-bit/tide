package com.tide.module.auth.sms;

/**
 * 短信发送接口（FR-03 验证码、FR-02 手机号登录、FR-50 找回密码共用）。
 *
 * <p>抽象这一层的原因是：短信是项目里唯一一个「按条计费」的外部依赖。
 * 把它隔离在接口后面，本地开发、自动化测试、演示环境都不需要真实账号，
 * 也不会因为跑一次测试就产生费用。
 */
public interface SmsSender {

    /**
     * 发送验证码。
     *
     * @param phone 中国大陆手机号
     * @param code  6 位数字验证码
     * @param scene 场景：REGISTER / LOGIN / RESET
     * @return 是否已受理。开发实现恒为 true；真实实现应返回服务商的提交结果，
     *         失败时由调用方决定是回滚还是提示重试
     */
    boolean send(String phone, String code, String scene);

    /**
     * 是否允许把验证码回显给前端。
     *
     * <p>只在开发模式为 true。这个开关存在的原因很实际：
     * 没有真实短信通道时，如果不回显，开发者根本无法完成注册流程。
     * 但生产环境回显就等于把验证码公开，所以必须能一键关掉。
     */
    boolean echoCode();
}
