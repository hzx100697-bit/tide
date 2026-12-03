package com.tide.module.auth.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 短信发送器（开发模式实现）。
 *
 * <p><b>为什么要抽成接口而不是直接调服务商 SDK</b>：
 * 短信通道是外部依赖，接入阿里云或腾讯云后，单元测试就没法跑了——
 * 每次测试都会真发一条短信、真扣钱。抽成接口后，测试与开发环境用本实现，
 * 生产换成服务商实现，业务代码一行不改。
 *
 * <p><b>本实现做了什么、没做什么</b>：
 * 验证码是<b>真的</b>——真随机生成、真存库、真校验 5 分钟有效期与频控。
 * 只有「送达」这一步没有做：不调用任何外部服务，只把验证码打到日志，
 * 并在接口响应里带回一个仅开发环境使用的提示字段。
 *
 * <p>这一点必须说清楚，因为它有个真实风险：<b>验证码会出现在日志和响应里</b>。
 * 若把这个实现带到生产环境，等于任何人都能看到别人的验证码。
 * 因此当 {@code tide.sms.mode=dev} 时，启动日志会打一条醒目 WARN；
 * 生产必须设置 {@code tide.sms.mode=real} 并提供真实实现。
 */
@Slf4j
@Component
public class LoggingSmsSender implements SmsSender {

    /** 仅开发模式允许把验证码回显给前端；生产置 false，接口就不再带这个字段 */
    private final boolean echoCode;

    public LoggingSmsSender(@Value("${tide.sms.echo-code:true}") boolean echoCode) {
        this.echoCode = echoCode;
        log.warn("短信通道使用开发模式：验证码只打印到日志，不会真正发送。"
                + "生产必须接入服务商并设置 tide.sms.mode=real，否则验证码会泄露到日志中");
    }

    @Override
    public boolean send(String phone, String code, String scene) {
        // 用 INFO 而不是 DEBUG：开发时要能直接在控制台看到，否则还得改日志级别
        log.info("【开发模式短信】手机号 {} 场景 {} 验证码 {}（5 分钟内有效）", phone, scene, code);
        return true;
    }

    @Override
    public boolean echoCode() {
        return echoCode;
    }
}
