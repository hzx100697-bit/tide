package com.tide.web.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 会员权益校验注解（FR-65）。
 *
 * <p>用法：{@code @RequireVip("report.export")}。
 * 值对应 {@code vip_feature.code}，便于按功能单独开关与配置免费额度。
 *
 * <p><b>为什么用注解而不是在业务代码里 if 判断</b>：
 * 权益点会越加越多，散落在各处的 if 迟早出现「这个接口忘了判」。
 * 注解 + 切面把校验收敛成一条规则，新增权益点只需要在方法上加一行。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireVip {

    /** 权益 key，如 report.export / wallpaper.upload */
    String value() default "";
}
