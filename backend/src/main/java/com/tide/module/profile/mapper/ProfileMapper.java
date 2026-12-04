package com.tide.module.profile.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

/** 个人中心与偏好设置（FR-50/57~59）。 */
@Mapper
public interface ProfileMapper {

    @Select("""
            SELECT id, username, nickname, avatar_url, role, verify_status, age_group,
                   status, minor_mode, daily_limit_min, created_at
            FROM user WHERE id = #{userId} AND deleted = 0
            """)
    Map<String, Object> selectUser(@Param("userId") Long userId);

    @Select("""
            SELECT nickname, avatar_url, bio, gender, birthday,
                   nickname_change_count, nickname_changed_at
            FROM user_profile WHERE user_id = #{userId} AND deleted = 0
            """)
    Map<String, Object> selectProfile(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO user_profile (user_id, nickname, avatar_url, created_at, updated_at)
            VALUES (#{userId}, #{nickname}, #{avatar}, NOW(3), NOW(3))
            ON DUPLICATE KEY UPDATE nickname = VALUES(nickname), avatar_url = VALUES(avatar_url)
            """)
    int upsertProfile(@Param("userId") Long userId,
                      @Param("nickname") String nickname,
                      @Param("avatar") String avatar);

    /** 昵称 7 天内限改 2 次：超过 7 天自动视为新一轮 */
    @Update("""
            UPDATE user_profile
            SET nickname = #{nickname},
                nickname_change_count = CASE
                    WHEN nickname_changed_at IS NULL
                      OR nickname_changed_at < DATE_SUB(NOW(3), INTERVAL 7 DAY) THEN 1
                    ELSE nickname_change_count + 1 END,
                nickname_changed_at = NOW(3)
            WHERE user_id = #{userId} AND deleted = 0
            """)
    int updateNickname(@Param("userId") Long userId, @Param("nickname") String nickname);

    @Update("""
            UPDATE user SET nickname = #{nickname}, updated_at = NOW(3)
            WHERE id = #{userId} AND deleted = 0
            """)
    int syncUserNickname(@Param("userId") Long userId, @Param("nickname") String nickname);

    @Update("""
            UPDATE user SET avatar_url = #{avatar}, updated_at = NOW(3)
            WHERE id = #{userId} AND deleted = 0
            """)
    int updateAvatar(@Param("userId") Long userId, @Param("avatar") String avatar);

    @Update("""
            UPDATE user_profile SET bio = #{bio}
            WHERE user_id = #{userId} AND deleted = 0
            """)
    int updateBio(@Param("userId") Long userId, @Param("bio") String bio);

    // ---------------- FR-58 / FR-59 偏好 ----------------

    @Select("""
            SELECT notify_daily, notify_weekly, notify_safety, privacy_guardian,
                   anonymous_stats, font_scale, high_contrast, login_protect,
                   daily_remind_time, weekly_remind_time, notify_anniversary,
                   notify_activity, notify_assessment, channel_webpush,
                   quiet_start, quiet_end
            FROM user_setting WHERE user_id = #{userId}
            """)
    Map<String, Object> selectSetting(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO user_setting (user_id) VALUES (#{userId})
            ON DUPLICATE KEY UPDATE user_id = user_id
            """)
    int ensureSetting(@Param("userId") Long userId);

    @Update("""
            UPDATE user_setting SET
                notify_daily = #{notifyDaily},
                notify_weekly = #{notifyWeekly},
                notify_safety = #{notifySafety},
                privacy_guardian = #{privacyGuardian},
                anonymous_stats = #{anonymousStats},
                login_protect = #{loginProtect},
                daily_remind_time = #{dailyTime},
                weekly_remind_time = #{weeklyTime},
                notify_anniversary = #{notifyAnniversary},
                notify_activity = #{notifyActivity},
                notify_assessment = #{notifyAssessment},
                channel_webpush = #{webpush},
                quiet_start = #{quietStart},
                quiet_end = #{quietEnd},
                font_scale = #{fontScale},
                high_contrast = #{highContrast}
            WHERE user_id = #{userId}
            """)
    int updateSetting(@Param("userId") Long userId,
                      @Param("notifyDaily") int notifyDaily,
                      @Param("notifyWeekly") int notifyWeekly,
                      @Param("notifySafety") int notifySafety,
                      @Param("privacyGuardian") int privacyGuardian,
                      @Param("anonymousStats") int anonymousStats,
                      @Param("loginProtect") int loginProtect,
                      @Param("dailyTime") String dailyTime,
                      @Param("weeklyTime") String weeklyTime,
                      @Param("notifyAnniversary") int notifyAnniversary,
                      @Param("notifyActivity") int notifyActivity,
                      @Param("notifyAssessment") int notifyAssessment,
                      @Param("webpush") int webpush,
                      @Param("quietStart") String quietStart,
                      @Param("quietEnd") String quietEnd,
                      @Param("fontScale") java.math.BigDecimal fontScale,
                      @Param("highContrast") int highContrast);
}
