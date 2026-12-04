package com.tide.module.exercise.extra;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 行为激活（FR-22）、情景练习（FR-23）、安全计划（FR-39）的 SQL。 */
@Mapper
public interface ExerciseExtraMapper {

    // ---------------- FR-22 行为激活 ----------------

    @Select("""
            SELECT id, title, activity_type, difficulty, planned_at, completed,
                   completed_at, mood_before, mood_after, note
            FROM activity_plan
            WHERE user_id = #{userId} AND deleted = 0
            ORDER BY completed, planned_at IS NULL, planned_at, id DESC
            LIMIT 200
            """)
    List<Map<String, Object>> selectActivities(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO activity_plan
                (user_id, title, activity_type, difficulty, planned_at, completed,
                 mood_before, note, created_at)
            VALUES (#{userId}, #{title}, #{type}, #{difficulty}, #{plannedAt}, 0,
                    #{moodBefore}, #{note}, NOW(3))
            """)
    int insertActivity(@Param("userId") Long userId,
                       @Param("title") String title,
                       @Param("type") String type,
                       @Param("difficulty") int difficulty,
                       @Param("plannedAt") LocalDateTime plannedAt,
                       @Param("moodBefore") Integer moodBefore,
                       @Param("note") String note);

    @Update("""
            UPDATE activity_plan
            SET completed = 1, completed_at = NOW(3), mood_after = #{moodAfter}
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int completeActivity(@Param("userId") Long userId,
                         @Param("id") Long id,
                         @Param("moodAfter") Integer moodAfter);

    @Update("""
            UPDATE activity_plan SET completed = 0, completed_at = NULL, mood_after = NULL
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int undoActivity(@Param("userId") Long userId, @Param("id") Long id);

    @Update("""
            UPDATE activity_plan SET deleted = 1
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int deleteActivity(@Param("userId") Long userId, @Param("id") Long id);

    /** 近 7 天：计划数 / 完成数。用于「连续未完成时降低难度」的提示 */
    @Select("""
            SELECT COUNT(*) AS total, SUM(completed) AS done
            FROM activity_plan
            WHERE user_id = #{userId} AND deleted = 0
              AND created_at >= DATE_SUB(NOW(3), INTERVAL 7 DAY)
            """)
    Map<String, Object> weekStats(@Param("userId") Long userId);

    // ---------------- FR-23 情景练习 ----------------

    @Select("""
            SELECT id, scenario, level, description, expect_anxiety, actual_anxiety,
                   plan_date, done, done_at, ack_notice
            FROM scenario_step
            WHERE user_id = #{userId} AND deleted = 0
            ORDER BY scenario, level
            """)
    List<Map<String, Object>> selectScenarios(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO scenario_step
                (user_id, scenario, level, description, expect_anxiety, plan_date,
                 done, ack_notice, created_at)
            VALUES (#{userId}, #{scenario}, #{level}, #{description}, #{expectAnxiety},
                    #{planDate}, 0, #{ack}, NOW(3))
            """)
    int insertScenario(@Param("userId") Long userId,
                       @Param("scenario") String scenario,
                       @Param("level") int level,
                       @Param("description") String description,
                       @Param("expectAnxiety") Integer expectAnxiety,
                       @Param("planDate") LocalDate planDate,
                       @Param("ack") int ack);

    @Update("""
            UPDATE scenario_step
            SET done = 1, done_at = NOW(3), actual_anxiety = #{actualAnxiety}
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int completeScenario(@Param("userId") Long userId,
                         @Param("id") Long id,
                         @Param("actualAnxiety") Integer actualAnxiety);

    @Update("""
            UPDATE scenario_step SET deleted = 1
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int deleteScenario(@Param("userId") Long userId, @Param("id") Long id);

    @Select("""
            SELECT COUNT(*) FROM scenario_step
            WHERE user_id = #{userId} AND deleted = 0 AND ack_notice = 0
            """)
    int countUnacked(@Param("userId") Long userId);

    // ---------------- FR-39 安全计划 ----------------

    @Select("""
            SELECT warning_signs, coping_skills, reasons_alive, trusted_people,
                   env_safety, updated_at
            FROM safety_plan WHERE user_id = #{userId}
            """)
    Map<String, Object> selectSafetyPlan(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO safety_plan
                (user_id, warning_signs, coping_skills, reasons_alive, trusted_people,
                 env_safety, created_at, updated_at)
            VALUES (#{userId}, #{warning}, #{coping}, #{reasons}, #{people}, #{env},
                    NOW(3), NOW(3))
            ON DUPLICATE KEY UPDATE
                warning_signs = VALUES(warning_signs), coping_skills = VALUES(coping_skills),
                reasons_alive = VALUES(reasons_alive), trusted_people = VALUES(trusted_people),
                env_safety = VALUES(env_safety)
            """)
    int upsertSafetyPlan(@Param("userId") Long userId,
                         @Param("warning") String warning,
                         @Param("coping") String coping,
                         @Param("reasons") String reasons,
                         @Param("people") String people,
                         @Param("env") String env);
}
