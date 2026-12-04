package com.tide.module.ai.insight;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 报告与建议所需的数据聚合（FR-35/36/41/42）。 */
@Mapper
public interface InsightMapper {

    @Select("""
            SELECT record_date AS d, AVG(mood_score) AS score, AVG(intensity) AS intensity,
                   COUNT(*) AS cnt
            FROM mood_record
            WHERE user_id = #{userId} AND record_date BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY record_date ORDER BY record_date
            """)
    List<Map<String, Object>> dailyMood(@Param("userId") Long userId,
                                        @Param("from") LocalDate from,
                                        @Param("to") LocalDate to);

    @Select("""
            SELECT COALESCE(emotion_word, '未标注') AS word, COUNT(*) AS cnt
            FROM mood_record
            WHERE user_id = #{userId} AND record_date BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY emotion_word ORDER BY cnt DESC LIMIT 5
            """)
    List<Map<String, Object>> topEmotions(@Param("userId") Long userId,
                                          @Param("from") LocalDate from,
                                          @Param("to") LocalDate to);

    @Select("""
            SELECT c.color_hex AS hex, c.color_name AS name, r.record_date AS d
            FROM mood_color c JOIN mood_record r ON r.id = c.mood_record_id
            WHERE c.user_id = #{userId} AND r.record_date BETWEEN #{from} AND #{to}
              AND c.deleted = 0 AND r.deleted = 0
            ORDER BY c.id
            """)
    List<Map<String, Object>> colors(@Param("userId") Long userId,
                                     @Param("from") LocalDate from,
                                     @Param("to") LocalDate to);

    @Select("""
            SELECT AVG(efficiency) AS avgEff, MIN(efficiency) AS minEff, MAX(efficiency) AS maxEff,
                   AVG(duration_min) AS avgDuration, COUNT(*) AS cnt
            FROM sleep_log
            WHERE user_id = #{userId} AND sleep_date BETWEEN #{from} AND #{to} AND deleted = 0
            """)
    Map<String, Object> sleepStats(@Param("userId") Long userId,
                                   @Param("from") LocalDate from,
                                   @Param("to") LocalDate to);

    @Select("""
            SELECT scale_code, total_score, level_label, level_code, risk_flag, created_at
            FROM assessment_result
            WHERE user_id = #{userId} AND created_at >= #{from}
            ORDER BY created_at DESC LIMIT 10
            """)
    List<Map<String, Object>> assessmentResults(@Param("userId") Long userId,
                                                @Param("from") java.time.LocalDateTime from);

    @Select("""
            SELECT distortion_codes FROM thought_record
            WHERE user_id = #{userId} AND deleted = 0
              AND DATE(created_at) BETWEEN #{from} AND #{to}
              AND distortion_codes IS NOT NULL AND distortion_codes <> ''
            """)
    List<String> distortionCodes(@Param("userId") Long userId,
                                 @Param("from") LocalDate from,
                                 @Param("to") LocalDate to);

    @Select("""
            SELECT COUNT(*) FROM thought_record
            WHERE user_id = #{userId} AND deleted = 0 AND DATE(created_at) BETWEEN #{from} AND #{to}
            """)
    int thoughtCount(@Param("userId") Long userId,
                     @Param("from") LocalDate from,
                     @Param("to") LocalDate to);

    @Select("""
            SELECT COUNT(*) FROM diary_entry
            WHERE user_id = #{userId} AND deleted = 0 AND entry_date BETWEEN #{from} AND #{to}
            """)
    int diaryCount(@Param("userId") Long userId,
                   @Param("from") LocalDate from,
                   @Param("to") LocalDate to);

    @Select("""
            SELECT COUNT(DISTINCT record_date) FROM mood_record
            WHERE user_id = #{userId} AND deleted = 0 AND record_date BETWEEN #{from} AND #{to}
            """)
    int activeDays(@Param("userId") Long userId,
                   @Param("from") LocalDate from,
                   @Param("to") LocalDate to);

    @Select("""
            SELECT COALESCE(SUM(total_minutes), 0) FROM usage_stat
            WHERE user_id = #{userId} AND stat_date BETWEEN #{from} AND #{to}
            """)
    int usageMinutes(@Param("userId") Long userId,
                     @Param("from") LocalDate from,
                     @Param("to") LocalDate to);

    @Select("""
            SELECT scene, content FROM prompt_config
            WHERE scene = #{scene} AND enabled = 1
            ORDER BY version_no DESC LIMIT 1
            """)
    Map<String, Object> activePrompt(@Param("scene") String scene);
}
