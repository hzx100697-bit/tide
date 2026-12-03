package com.tide.module.auth.service.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.util.JwtUtil;
import com.tide.module.auth.dto.LoginDTO;
import com.tide.module.auth.dto.RegisterDTO;
import com.tide.module.auth.entity.User;
import com.tide.module.auth.mapper.UserMapper;
import com.tide.module.auth.service.AuthService;
import com.tide.module.auth.service.SmsCodeService;
import com.tide.module.auth.util.PasswordPolicy;
import com.tide.module.auth.vo.LoginVO;
import com.tide.module.membership.service.VipQueryService;
import com.tide.web.interceptor.TokenBlacklist;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 认证实现（5.2 节）。
 *
 * <p>事务边界在本类方法上：一个方法对应一个完整业务动作。
 * Controller 不开事务——否则一次请求里多个 Service 调用会被绑进同一事务，粒度过粗。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserMapper userMapper;
    private final JwtUtil jwtUtil;
    private final BCryptPasswordEncoder passwordEncoder;
    private final TokenBlacklist blacklistService;
    private final VipQueryService vipQueryService;
    private final SmsCodeService smsCodeService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO register(RegisterDTO dto) {
        // 1. 密码强度（FR-03）。放在最前面：规则不满足就没必要查库、发短信
        List<String> pwdErrors = PasswordPolicy.check(dto.getPassword(), dto.getUsername());
        if (!pwdErrors.isEmpty()) {
            // 一次列出全部问题，别让用户改一条再撞下一条
            throw BizException.of(ErrorCode.VALIDATION_FAILED, String.join("；", pwdErrors));
        }

        // 2. 用户名与手机号唯一性。先查这两项再校验验证码：
        //    若用户名已存在，让用户白等一次验证码校验是浪费；
        //    更重要的是，已注册用户重试时不该再消耗一次短信配额
        if (userMapper.selectByUsername(dto.getUsername()) != null) {
            throw BizException.of(ErrorCode.CONFLICT, "该用户名已被注册");
        }
        if (userMapper.selectByPhone(dto.getPhone()) != null) {
            throw BizException.of(ErrorCode.CONFLICT, "该手机号已被注册");
        }

        // 3. 校验验证码。成功即作废，保证一码一用
        String verifyError = smsCodeService.verify(dto.getPhone(), "REGISTER", dto.getCode());
        if (verifyError != null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, verifyError);
        }

        User user = new User();
        user.setUsername(dto.getUsername());
        user.setPasswordHash(passwordEncoder.encode(dto.getPassword()));
        user.setPhone(dto.getPhone());
        user.setNickname(dto.getNickname() == null || dto.getNickname().isBlank()
                ? dto.getUsername() : dto.getNickname());
        user.setRole("USER");
        user.setVerifyStatus("UNVERIFIED");
        user.setAgeGroup("UNKNOWN");
        user.setStatus("ACTIVE");
        userMapper.insert(user);

        return buildLoginVO(user);
    }

    @Override
    public LoginVO login(LoginDTO dto) {
        User user = dto.getAccount().matches("^1[3-9]\\d{9}$")
                ? userMapper.selectByPhone(dto.getAccount())
                : userMapper.selectByUsername(dto.getAccount());

        // 账号不存在与密码错误返回同一提示，避免被用来枚举账号
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPasswordHash())) {
            throw BizException.of(ErrorCode.UNAUTHORIZED, "账号或密码不正确");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "账号状态异常，请联系管理员");
        }
        return buildLoginVO(user);
    }

    @Override
    public void logout(String jti, long remainingSeconds) {
        blacklistService.blacklist(jti, remainingSeconds);
    }

    private LoginVO buildLoginVO(User user) {
        boolean vip = vipQueryService.isVip(user.getId());
        String jti = UUID.randomUUID().toString().replace("-", "");
        String token = jwtUtil.issueAccessToken(
                user.getId(), user.getRole(), user.getAgeGroup(), vip, jti);

        LoginVO vo = new LoginVO();
        vo.setAccessToken(token);
        vo.setExpiresIn(jwtUtil.getAccessExpireMinutes() * 60);
        vo.setUserId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setRole(user.getRole());
        vo.setAgeGroup(user.getAgeGroup());
        vo.setVip(vip);
        vo.setVerifyRequired(!"VERIFIED".equals(user.getVerifyStatus()));
        return vo;
    }
}
