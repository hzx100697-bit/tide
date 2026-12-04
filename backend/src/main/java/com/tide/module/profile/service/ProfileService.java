package com.tide.module.profile.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.membership.service.VipQueryService;
import com.tide.module.profile.SensitiveWords;
import com.tide.module.profile.mapper.ProfileMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 个人中心：昵称头像（FR-50）、通知偏好（FR-58）、隐私设置（FR-59）、
 * 账号安全概览（FR-57）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileService {

    /** 预设头像库：用 emoji + 渐变色代替 40 张插画，效果一致且零资源成本 */
    private static final String[] AVATAR_PRESETS = {
            "🌊", "🌙", "⭐", "☁️", "🌿", "🍃", "🌱", "🌼",
            "🐚", "🐟", "🐳", "🦋", "🐰", "🐱", "🐶", "🦊",
            "🌵", "🌲", "🍀", "🌻", "☀️", "🌤", "🌈", "❄️",
            "🎈", "🎧", "📖", "☕", "🫖", "🕯", "🧸", "🪴",
            "🏔", "🌅", "🌌", "🛶", "⚓", "🧭", "🗺", "🪁"
    };

    private final ProfileMapper mapper;
    private final SensitiveWords sensitiveWords;
    private final VipQueryService vipQueryService;

    public Map<String, Object> detail(Long userId) {
        Map<String, Object> user = mapper.selectUser(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "账号不存在");
        }
        Map<String, Object> profile = mapper.selectProfile(userId);
        Map<String, Object> setting = settings(userId);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("userId", user.get("id"));
        r.put("username", user.get("username"));
        r.put("nickname", profile != null && profile.get("nickname") != null
                ? profile.get("nickname") : user.get("nickname"));
        r.put("avatar", user.get("avatar_url"));
        r.put("bio", profile == null ? null : profile.get("bio"));
        r.put("role", user.get("role"));
        r.put("verifyStatus", user.get("verify_status"));
        r.put("ageGroup", user.get("age_group"));
        r.put("minorMode", ((Number) user.get("minor_mode")).intValue() == 1);
        r.put("dailyLimitMin", user.get("daily_limit_min"));
        r.put("vip", vipQueryService.isVip(userId));
        r.put("createdAt", user.get("created_at"));
        r.put("settings", setting);
        r.put("avatarPresets", AVATAR_PRESETS);
        r.put("privacyNote", "本系统没有社交功能，昵称与头像只用于个人界面识别，不对外展示");
        return r;
    }

    /**
     * 修改昵称（FR-50）。
     *
     * <p>频控是「7 天内 2 次」，判定放在 SQL 里：把「上次修改时间是否超出 7 天」
     * 与「本轮已改次数」当成一次原子更新，避免先查后写的竞态。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateNickname(Long userId, String nickname) {
        String n = nickname == null ? "" : nickname.trim();
        if (n.length() < 2 || n.length() > 16) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "昵称应为 2~16 个字符");
        }
        if (n.matches(".*[<>\\x00-\\x1F].*")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "昵称不能包含尖括号或控制字符");
        }
        String hit = sensitiveWords.hit(n);
        if (hit != null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "昵称包含不适合展示的词语");
        }

        Map<String, Object> profile = mapper.selectProfile(userId);
        if (profile == null) {
            mapper.upsertProfile(userId, n, null);
        } else {
            Object changedAt = profile.get("nickname_changed_at");
            int count = profile.get("nickname_change_count") == null ? 0
                    : ((Number) profile.get("nickname_change_count")).intValue();
            if (changedAt != null) {
                LocalDateTime at = toLdt(changedAt);
                long days = ChronoUnit.DAYS.between(at, LocalDateTime.now());
                if (days < 7 && count >= 2) {
                    throw BizException.of(ErrorCode.CONFLICT,
                            "昵称 7 天内最多修改 2 次，还需等 " + (7 - days) + " 天");
                }
            }
            mapper.updateNickname(userId, n);
        }
        mapper.syncUserNickname(userId, n);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("nickname", n);
        r.put("note", "昵称 7 天内最多修改 2 次");
        return r;
    }

    /** 头像：预设（emoji key）或已上传的 URL */
    public Map<String, Object> updateAvatar(Long userId, String avatar) {
        String a = avatar == null ? "" : avatar.trim();
        if (a.isEmpty()) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请选择一个头像");
        }
        if (a.length() > 512) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "头像地址过长");
        }
        // 只允许 http(s) 或 data:image，禁止 javascript: 等可执行协议
        if (a.contains(":") && !a.startsWith("http://") && !a.startsWith("https://")
                && !a.startsWith("data:image/") && !a.startsWith("preset:")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "头像地址不合法");
        }
        mapper.updateAvatar(userId, a);
        Map<String, Object> profile = mapper.selectProfile(userId);
        if (profile == null) {
            // 有些账号是在 user_profile 之前创建的，先补一行再同步展示字段
            mapper.upsertProfile(userId, null, a);
        }
        return Map.of("avatar", a);
    }

    public Map<String, Object> updateBio(Long userId, String bio) {
        String b = bio == null ? "" : bio.trim();
        if (b.length() > 200) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "简介最多 200 字");
        }
        Map<String, Object> profile = mapper.selectProfile(userId);
        if (profile == null) {
            mapper.upsertProfile(userId, null, null);
        }
        mapper.updateBio(userId, b);
        return Map.of("bio", b);
    }

    // ==================================================================
    // FR-58 / FR-59 偏好
    // ==================================================================

    public Map<String, Object> settings(Long userId) {
        Map<String, Object> s = mapper.selectSetting(userId);
        if (s == null) {
            mapper.ensureSetting(userId);
            s = mapper.selectSetting(userId);
        }
        Map<String, Object> r = new LinkedHashMap<>(s);
        // 危机短信不可关闭（FR-58 的安全底线），这里显式回传，避免前端误做成开关
        r.put("safetyChannelLocked", true);
        r.put("note", "危机类提醒（安全事件后的关怀短信）不可关闭，这属于安全底线");
        // 免打扰时段不作用于危机类
        r.put("quietScope", "仅作用于日常提醒；危机类提醒不受免打扰影响");
        return r;
    }

    public Map<String, Object> saveSettings(Long userId, Map<String, Object> body) {
        if (mapper.selectSetting(userId) == null) {
            mapper.ensureSetting(userId);
        }
        String dailyTime = time(body.get("dailyRemindTime"), "21:00");
        String weeklyTime = time(body.get("weeklyRemindTime"), "20:00");
        String quietStart = time(body.get("quietStart"), "23:00");
        String quietEnd = time(body.get("quietEnd"), "07:00");
        BigDecimal fontScale = BigDecimal.valueOf(fontScale(body.get("fontScale")));

        mapper.updateSetting(userId,
                flag(body, "notifyDaily", 1),
                flag(body, "notifyWeekly", 1),
                // 危机通知恒为 1，不接受前端传 0
                1,
                flag(body, "privacyGuardian", 1),
                flag(body, "anonymousStats", 0),
                flag(body, "loginProtect", 1),
                dailyTime, weeklyTime,
                flag(body, "notifyAnniversary", 1),
                flag(body, "notifyActivity", 1),
                flag(body, "notifyAssessment", 1),
                flag(body, "channelWebpush", 0),
                quietStart, quietEnd, fontScale,
                flag(body, "highContrast", 0));
        return settings(userId);
    }

    private static int flag(Map<String, Object> body, String key, int def) {
        Object v = body.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof Boolean b) {
            return b ? 1 : 0;
        }
        return ((Number) v).intValue() != 0 ? 1 : 0;
    }

    private static String time(Object v, String def) {
        if (v == null || v.toString().isBlank()) {
            return def;
        }
        String s = v.toString().trim();
        if (!s.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "时间格式应为 HH:mm");
        }
        return s;
    }

    private static double fontScale(Object v) {
        if (v == null) {
            return 1.0;
        }
        double d = ((Number) v).doubleValue();
        if (d < 0.85 || d > 1.5) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "字号比例应在 0.85~1.5 之间");
        }
        return Math.round(d * 100) / 100.0;
    }

    private static LocalDateTime toLdt(Object v) {
        if (v instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return LocalDateTime.parse(v.toString().replace(" ", "T"));
    }
}
