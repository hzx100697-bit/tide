package com.tide.module.minor.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 未成年人守护与家长监护（FR-43~45、FR-53~56）。 */
@Mapper
public interface MinorMapper {

    @Select("""
            SELECT minor_mode, daily_limit_min, age_group FROM user
            WHERE id = #{userId} AND deleted = 0
            """)
    Map<String, Object> minorState(@Param("userId") Long userId);

    @Select("""
            SELECT total_minutes, night_minutes, ai_calls FROM usage_stat
            WHERE user_id = #{userId} AND stat_date = #{date}
            """)
    Map<String, Object> usage(@Param("userId") Long userId, @Param("date") LocalDate date);

    @Insert("""
            INSERT INTO usage_stat (user_id, stat_date, total_minutes, night_minutes, ai_calls, updated_at)
            VALUES (#{userId}, #{date}, #{minutes}, #{nightMinutes}, 0, NOW(3))
            ON DUPLICATE KEY UPDATE
                total_minutes = total_minutes + #{minutes},
                night_minutes = night_minutes + #{nightMinutes}
            """)
    int addUsage(@Param("userId") Long userId,
                 @Param("date") LocalDate date,
                 @Param("minutes") int minutes,
                 @Param("nightMinutes") int nightMinutes);

    @Select("""
            SELECT stat_date, total_minutes, night_minutes FROM usage_stat
            WHERE user_id = #{userId} AND stat_date BETWEEN #{from} AND #{to}
            ORDER BY stat_date
            """)
    List<Map<String, Object>> usageRange(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    // ---------------- FR-53 绑定 ----------------

    @Select("""
            SELECT g.id, g.guardian_id, g.child_id, g.state, g.relation, g.consent_at, g.created_at,
                   u.nickname AS child_nickname, u.username AS child_username
            FROM guardian_binding g JOIN user u ON u.id = g.child_id
            WHERE g.guardian_id = #{userId} AND g.deleted = 0 AND g.state <> 'REVOKED'
            ORDER BY g.id DESC
            """)
    List<Map<String, Object>> children(@Param("userId") Long userId);

    @Select("""
            SELECT g.id, g.guardian_id, g.child_id, g.state, g.relation, g.created_at,
                   u.nickname AS guardian_nickname, u.username AS guardian_username
            FROM guardian_binding g JOIN user u ON u.id = g.guardian_id
            WHERE g.child_id = #{userId} AND g.deleted = 0 AND g.state <> 'REVOKED'
            ORDER BY g.id DESC
            """)
    List<Map<String, Object>> guardians(@Param("userId") Long userId);

    @Select("""
            SELECT COUNT(*) FROM guardian_binding
            WHERE guardian_id = #{guardianId} AND state <> 'REVOKED' AND deleted = 0
            """)
    int countChildren(@Param("guardianId") Long guardianId);

    @Select("""
            SELECT COUNT(*) FROM guardian_binding
            WHERE child_id = #{childId} AND state <> 'REVOKED' AND deleted = 0
            """)
    int countGuardians(@Param("childId") Long childId);

    @Select("""
            SELECT id, state FROM guardian_binding
            WHERE guardian_id = #{guardianId} AND child_id = #{childId} AND deleted = 0
            """)
    Map<String, Object> binding(@Param("guardianId") Long guardianId,
                                @Param("childId") Long childId);

    @Insert("""
            INSERT INTO guardian_binding (guardian_id, child_id, state, relation, created_at)
            VALUES (#{guardianId}, #{childId}, 'REQUESTED', #{relation}, NOW(3))
            """)
    int insertBinding(@Param("guardianId") Long guardianId,
                      @Param("childId") Long childId,
                      @Param("relation") String relation);

    @Update("""
            UPDATE guardian_binding SET state = 'ACTIVE', consent_at = NOW(3)
            WHERE id = #{id} AND child_id = #{childId} AND state = 'REQUESTED'
            """)
    int confirmBinding(@Param("id") Long id, @Param("childId") Long childId);

    @Update("""
            UPDATE guardian_binding SET state = 'REVOKED', revoked_at = NOW(3)
            WHERE id = #{id} AND (child_id = #{userId} OR guardian_id = #{userId})
            """)
    int revokeBinding(@Param("id") Long id, @Param("userId") Long userId);

    @Insert("""
            INSERT INTO guardian_view_log (guardian_id, child_id, data_category, ip, created_at)
            VALUES (#{guardianId}, #{childId}, #{category}, #{ip}, NOW(3))
            """)
    int logView(@Param("guardianId") Long guardianId,
                @Param("childId") Long childId,
                @Param("category") String category,
                @Param("ip") String ip);

    @Select("""
            SELECT data_category, created_at FROM guardian_view_log
            WHERE child_id = #{childId} ORDER BY id DESC LIMIT 50
            """)
    List<Map<String, Object>> viewLogs(@Param("childId") Long childId);

    // ---------------- FR-54 概况（只取状态，不取内容） ----------------

    @Select("""
            SELECT record_date AS d, AVG(mood_score) AS score
            FROM mood_record
            WHERE user_id = #{userId} AND deleted = 0 AND record_date BETWEEN #{from} AND #{to}
            GROUP BY record_date ORDER BY record_date
            """)
    List<Map<String, Object>> moodTrend(@Param("userId") Long userId,
                                        @Param("from") LocalDate from,
                                        @Param("to") LocalDate to);

    @Select("""
            SELECT r.record_date AS d, c.color_hex AS hex
            FROM mood_color c JOIN mood_record r ON r.id = c.mood_record_id
            WHERE r.user_id = #{userId} AND r.deleted = 0
              AND r.record_date BETWEEN #{from} AND #{to}
            ORDER BY c.id DESC
            """)
    List<Map<String, Object>> colorTrend(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    @Select("""
            SELECT sleep_date AS d, duration_min, efficiency FROM sleep_log
            WHERE user_id = #{userId} AND deleted = 0 AND sleep_date BETWEEN #{from} AND #{to}
            ORDER BY sleep_date
            """)
    List<Map<String, Object>> sleepTrend(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    @Select("""
            SELECT COUNT(*) FROM safety_event
            WHERE user_id = #{userId} AND created_at >= #{from}
            """)
    int riskCount(@Param("userId") Long userId,
                  @Param("from") java.time.LocalDateTime from);

    // ---------------- FR-55 申诉 ----------------

    @Insert("""
            INSERT INTO appeal_record (user_id, current_group, claim_group, evidence, state, created_at)
            VALUES (#{userId}, #{current}, #{claim}, #{evidence}, 'PENDING', NOW(3))
            """)
    int insertAppeal(@Param("userId") Long userId,
                     @Param("current") String current,
                     @Param("claim") String claim,
                     @Param("evidence") String evidence);

    @Select("""
            SELECT id, current_group, claim_group, evidence, state, review_note,
                   created_at, reviewed_at
            FROM appeal_record WHERE user_id = #{userId} ORDER BY id DESC LIMIT 20
            """)
    List<Map<String, Object>> appeals(@Param("userId") Long userId);

    @Select("""
            SELECT id, user_id, current_group, claim_group, evidence, state, created_at
            FROM appeal_record WHERE state = 'PENDING' ORDER BY id LIMIT 100
            """)
    List<Map<String, Object>> pendingAppeals();

    @Update("""
            UPDATE appeal_record
            SET state = #{state}, reviewer_id = #{reviewerId}, review_note = #{note},
                reviewed_at = NOW(3)
            WHERE id = #{id} AND state = 'PENDING'
            """)
    int reviewAppeal(@Param("id") Long id,
                     @Param("state") String state,
                     @Param("reviewerId") Long reviewerId,
                     @Param("note") String note);

    @Update("""
            UPDATE user SET age_group = #{group}, minor_mode = #{minor},
                            verify_status = 'VERIFIED', updated_at = NOW(3)
            WHERE id = #{userId}
            """)
    int applyAgeGroup(@Param("userId") Long userId,
                      @Param("group") String group,
                      @Param("minor") int minor);

    @Update("""
            UPDATE user SET daily_limit_min = #{minutes}, updated_at = NOW(3)
            WHERE id = #{userId}
            """)
    int updateDailyLimit(@Param("userId") Long userId, @Param("minutes") int minutes);
}
