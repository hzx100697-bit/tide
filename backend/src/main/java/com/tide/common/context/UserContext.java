package com.tide.common.context;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 当前请求的身份上下文。由 AuthInterceptor 从 JWT 解析后放入 ThreadLocal。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserContext {

    private Long userId;
    private String role;
    private String ageGroup;
    private Boolean vip;
    /** 令牌唯一标识，登出时用于写黑名单 */
    private String jti;
}
