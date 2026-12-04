package com.tide.module.admin.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 系统管理（FR-46/47/48）。 */
@Mapper
public interface AdminMapper {

    // ---------------- FR-47 提示词 ----------------

    @Select("""
            SELECT id, scene, version_no, content, enabled, traffic_pct, temperature, max_tokens,
                   remark, created_at
            FROM prompt_config WHERE scene = #{scene} ORDER BY version_no DESC
            """)
    List<Map<String, Object>> prompts(@Param("scene") String scene);

    @Select("SELECT COALESCE(MAX(version_no), 0) FROM prompt_config WHERE scene = #{scene}")
    int maxVersion(@Param("scene") String scene);

    @Insert("""
            INSERT INTO prompt_config (scene, version_no, content, enabled, traffic_pct,
                                       temperature, max_tokens, remark, created_at)
            VALUES (#{scene}, #{version}, #{content}, 0, 100, #{temperature}, #{maxTokens},
                    #{remark}, NOW(3))
            """)
    int insertPrompt(@Param("scene") String scene,
                     @Param("version") int version,
                     @Param("content") String content,
                     @Param("temperature") java.math.BigDecimal temperature,
                     @Param("maxTokens") int maxTokens,
                     @Param("remark") String remark);

    /** 启用某版本前先关掉同场景其它版本：同时有两个 enabled 会导致行为不确定 */
    @Update("""
            UPDATE prompt_config SET enabled = 0 WHERE scene = #{scene}
            """)
    int disableScene(@Param("scene") String scene);

    @Update("""
            UPDATE prompt_config SET enabled = 1 WHERE id = #{id}
            """)
    int enablePrompt(@Param("id") Long id);

    // ---------------- FR-48 审计 ----------------

    @Select("""
            SELECT id, user_id, level, state, channel, keyword, action, created_at
            FROM safety_event
            WHERE (#{level} IS NULL OR level = #{level})
              AND created_at BETWEEN #{from} AND #{to}
            ORDER BY created_at DESC LIMIT 200
            """)
    List<Map<String, Object>> safetyEvents(@Param("level") Integer level,
                                           @Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to);

    @Select("""
            SELECT id, admin_id, action, target_type, target_id, detail, ip, created_at
            FROM admin_operation_log
            WHERE (#{action} IS NULL OR action = #{action})
              AND created_at BETWEEN #{from} AND #{to}
            ORDER BY created_at DESC LIMIT 200
            """)
    List<Map<String, Object>> adminLogs(@Param("action") String action,
                                        @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to);

    @Select("""
            SELECT id, user_id, scene, model, elapsed_ms, result_code, risk_level, created_at
            FROM ai_audit
            WHERE created_at BETWEEN #{from} AND #{to}
            ORDER BY created_at DESC LIMIT 200
            """)
    List<Map<String, Object>> aiAudits(@Param("from") LocalDateTime from,
                                       @Param("to") LocalDateTime to);

    @Insert("""
            INSERT INTO admin_operation_log (admin_id, action, target_type, target_id, detail, ip, created_at)
            VALUES (#{adminId}, #{action}, #{targetType}, #{targetId}, #{detail}, #{ip}, NOW(3))
            """)
    int log(@Param("adminId") Long adminId,
            @Param("action") String action,
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("detail") String detail,
            @Param("ip") String ip);

    // ---------------- FR-68 人工审核 ----------------

    @Select("""
            SELECT id, user_id, method, school, degree, enroll_year, graduate_year, student_no,
                   state, created_at
            FROM student_verification WHERE state = 'PENDING' ORDER BY id
            """)
    List<Map<String, Object>> pendingStudents();

    @Update("""
            UPDATE student_verification
            SET state = #{state}, reject_reason = #{reason},
                verify_at = IF(#{state} = 'APPROVED', NOW(3), verify_at),
                expire_at = IF(#{state} = 'APPROVED', DATE_ADD(NOW(3), INTERVAL 12 MONTH), expire_at),
                evidence = IF(#{state} = 'APPROVED', NULL, evidence)
            WHERE id = #{id} AND state = 'PENDING'
            """)
    int reviewStudent(@Param("id") Long id,
                      @Param("state") String state,
                      @Param("reason") String reason);

    // ---------------- 概览 ----------------

    @Select("SELECT COUNT(*) FROM user WHERE deleted = 0")
    int userCount();

    @Select("SELECT COUNT(*) FROM mood_record WHERE deleted = 0")
    int moodCount();

    @Select("""
            SELECT COUNT(*) FROM safety_event WHERE state <> 'CLOSED'
            """)
    int openSafetyEvents();
}
