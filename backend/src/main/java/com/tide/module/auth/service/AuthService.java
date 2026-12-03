package com.tide.module.auth.service;

import com.tide.module.auth.dto.LoginDTO;
import com.tide.module.auth.dto.RegisterDTO;
import com.tide.module.auth.vo.LoginVO;

public interface AuthService {

    /** 注册。返回登录态，免去注册后二次登录 */
    LoginVO register(RegisterDTO dto);

    /** 登录 */
    LoginVO login(LoginDTO dto);

    /** 登出：把当前 jti 写入黑名单 */
    void logout(String jti, long remainingSeconds);
}
