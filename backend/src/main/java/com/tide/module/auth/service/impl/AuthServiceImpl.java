package com.tide.module.auth.service.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.util.JwtUtil;
import com.tide.module.auth.dto.LoginDTO;
import com.tide.module.auth.dto.RegisterDTO;
import com.tide.module.auth.entity.User;
import com.tide.module.auth.mapper.AccountMapper;
import com.tide.module.auth.mapper.UserMapper;
import com.tide.module.auth.service.AuthService;
import com.tide.module.auth.service.SmsCodeService;
import com.tide.module.auth.util.LoginGuard;
import com.tide.module.profile.SensitiveWords;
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
    private final LoginGuard loginGuard;
    private final AccountMapper accountMapper;
    private final SensitiveWords sensitiveWords;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginVO register(RegisterDTO dto) {
        // 1. 密码强度（FR-03）。放在最前面：规则不满足就没必要查库、发短信
        List<String> pwdErrors = PasswordPolicy.check(dto.getPassword(), dto.getUsername());
        if (!pwdErrors.isEmpty()) {
            // 一次列出全部问题，别让用户改一条再撞下一条
            throw BizException.of(ErrorCode.VALIDATION_FAILED, String.join("；", pwdErrors));
        }

        // FR-03：用户名不得含敏感词。放在查库之前——不合规的名字不必再查
        if (!sensitiveWords.ok(dto.getUsername())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "用户名包含不适合展示的词语");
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
        // FR-01：先看锁定，再碰数据库。锁定期间连「账号是否存在」都不该泄漏
        long locked = loginGuard.lockedMinutes(dto.getAccount());
        if (locked > 0) {
            throw BizException.of(ErrorCode.FORBIDDEN,
                    "失败次数过多，账号已临时锁定，请 " + locked + " 分钟后再试");
        }

        User user = dto.getAccount().matches("^1[3-9]\\d{9}$")
                ? userMapper.selectByPhone(dto.getAccount())
                : userMapper.selectByUsername(dto.getAccount());

        if (user == null) {
            loginGuard.onFail(dto.getAccount());
            // 账号不存在与密码错误返回同一提示，避免被用来枚举账号
            throw BizException.of(ErrorCode.UNAUTHORIZED, "账号或密码不正确");
        }

        // FR-02：给了验证码就走验证码通道，否则走密码通道
        boolean byCode = dto.getCode() != null && !dto.getCode().isBlank();
        if (byCode) {
            String err = smsCodeService.verify(user.getPhone(), "LOGIN", dto.getCode());
            if (err != null) {
                loginGuard.onFail(dto.getAccount());
                throw BizException.of(ErrorCode.UNAUTHORIZED, err);
            }
        } else {
            if (dto.getPassword() == null || dto.getPassword().isBlank()) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "请输入密码或获取验证码");
            }
            if (!passwordEncoder.matches(dto.getPassword(), user.getPasswordHash())) {
                loginGuard.onFail(dto.getAccount());
                throw BizException.of(ErrorCode.UNAUTHORIZED, "账号或密码不正确");
            }
        }

        if (!"ACTIVE".equals(user.getStatus())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "账号状态异常，请联系管理员");
        }

        loginGuard.onSuccess(dto.getAccount());
        recordDevice(user, byCode);
        return buildLoginVO(user);
    }

    /**
     * 记录登录设备（FR-57）。
     *
     * <p>设备信息只用于「我在哪台设备登录过」与强制下线，不做风控决策。
     * 记录失败不能影响登录本身——写入日志后继续，否则数据库抖动会把人挡在门外。
     */
    private void recordDevice(User user, boolean byCode) {
        try {
            String ua = "";
            var attrs = (org.springframework.web.context.request.ServletRequestAttributes)
                    org.springframework.web.context.request.RequestContextHolder
                            .currentRequestAttributes();
            String ip = null;
            if (attrs != null) {
                var req = attrs.getRequest();
                ua = req.getHeader("User-Agent");
                ip = req.getRemoteAddr();
            }
            String name = deviceName(ua);
            accountMapper.insertDevice(user.getId(), name,
                    Integer.toHexString((ua == null ? "" : ua).hashCode()), ip);
        } catch (Exception e) {
            log.debug("记录登录设备失败，不影响登录: {}", e.getMessage());
        }
    }

    private String deviceName(String ua) {
        if (ua == null) {
            return "未知设备";
        }
        String os = ua.contains("Windows") ? "Windows"
                : ua.contains("Mac OS") ? "macOS"
                : ua.contains("Android") ? "Android"
                : ua.contains("iPhone") || ua.contains("iPad") ? "iOS" : "其他";
        String browser = ua.contains("Edg/") ? "Edge"
                : ua.contains("Chrome") ? "Chrome"
                : ua.contains("Firefox") ? "Firefox"
                : ua.contains("Safari") ? "Safari" : "浏览器";
        return os + " · " + browser;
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
