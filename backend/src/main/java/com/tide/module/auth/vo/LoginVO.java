package com.tide.module.auth.vo;

import lombok.Data;

/** 登录返回。只含前端需要的东西，不含 passwordHash。 */
@Data
public class LoginVO {

    private String accessToken;
    private String tokenType = "Bearer";
    private long expiresIn;
    private Long userId;
    private String nickname;
    private String role;
    private String ageGroup;
    private Boolean vip;
    private Boolean verifyRequired;
}
