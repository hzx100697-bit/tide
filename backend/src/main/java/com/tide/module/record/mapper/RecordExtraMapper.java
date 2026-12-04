package com.tide.module.record.mapper;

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

/**
 * 记录板块的补充查询（FR-11~18）。
 *
 * <p>心情与色彩已有各自的 Mapper，这里只放「日历聚合、纪念日、睡眠、打卡、附件」
 * 这些原先没有实现的部分。
 */
@Mapper
public interface RecordExtraMapper {

    // ---------------- FR-11 / FR-18 日历聚合 ----------------

    @Select("""
            SELECT record_date AS d, AVG(mood_score) AS avgScore, AVG(intensity) AS avgIntensity,
                   COUNT(*) AS cnt,
                   SUBSTRING_INDEX(GROUP_CONCAT(emotion_word ORDER BY id SEPARATOR '|'), '|', 1) AS word
            FROM mood_record
            WHERE user_id = #{userId} AND record_date BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY record_date
            """)
    List<Map<String, Object>> moodByDay(@Param("userId") Long userId,
                                        @Param("from") LocalDate from,
                                        @Param("to") LocalDate to);

    /** 当日主色：取该日最后写入的一条色彩记录 */
    @Select("""
            SELECT r.record_date AS d, c.color_hex AS hex, c.color_name AS name
            FROM mood_color c
            JOIN mood_record r ON r.id = c.mood_record_id
            WHERE c.user_id = #{userId} AND r.record_date BETWEEN #{from} AND #{to}
              AND c.deleted = 0 AND r.deleted = 0
            ORDER BY c.id DESC
            """)
    List<Map<String, Object>> colorsByDay(@Param("userId") Long userId,
                                          @Param("from") LocalDate from,
                                          @Param("to") LocalDate to);

    @Select("""
            SELECT entry_date AS d, COUNT(*) AS cnt FROM diary_entry
            WHERE user_id = #{userId} AND entry_date BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY entry_date
            """)
    List<Map<String, Object>> diaryByDay(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    @Select("""
            SELECT DATE(created_at) AS d, COUNT(*) AS cnt FROM thought_record
            WHERE user_id = #{userId} AND DATE(created_at) BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY DATE(created_at)
            """)
    List<Map<String, Object>> thoughtByDay(@Param("userId") Long userId,
                                           @Param("from") LocalDate from,
                                           @Param("to") LocalDate to);

    @Select("""
            SELECT DATE(submitted_at) AS d, COUNT(*) AS cnt FROM assessment
            WHERE user_id = #{userId} AND status = 'SUBMITTED'
              AND DATE(submitted_at) BETWEEN #{from} AND #{to} AND deleted = 0
            GROUP BY DATE(submitted_at)
            """)
    List<Map<String, Object>> assessmentByDay(@Param("userId") Long userId,
                                              @Param("from") LocalDate from,
                                              @Param("to") LocalDate to);

    @Select("""
            SELECT sleep_date AS d, efficiency FROM sleep_log
            WHERE user_id = #{userId} AND sleep_date BETWEEN #{from} AND #{to} AND deleted = 0
            """)
    List<Map<String, Object>> sleepByDay(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    // ---------------- FR-12 纪念日 ----------------

    @Select("""
            SELECT id, event_type, title, event_date, repeat_yearly, remind_days,
                   icon, bg_color, note
            FROM calendar_event
            WHERE user_id = #{userId} AND deleted = 0
            ORDER BY event_date
            """)
    List<Map<String, Object>> selectEvents(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO calendar_event
                (user_id, event_type, title, event_date, repeat_yearly, remind_days,
                 icon, bg_color, note, created_at)
            VALUES (#{userId}, #{eventType}, #{title}, #{eventDate}, #{repeatYearly}, #{remindDays},
                    #{icon}, #{bgColor}, #{note}, NOW(3))
            """)
    int insertEvent(@Param("userId") Long userId,
                    @Param("eventType") String eventType,
                    @Param("title") String title,
                    @Param("eventDate") LocalDate eventDate,
                    @Param("repeatYearly") int repeatYearly,
                    @Param("remindDays") Integer remindDays,
                    @Param("icon") String icon,
                    @Param("bgColor") String bgColor,
                    @Param("note") String note);

    @Update("""
            UPDATE calendar_event
            SET title = #{title}, event_date = #{eventDate}, repeat_yearly = #{repeatYearly},
                remind_days = #{remindDays}, icon = #{icon}, bg_color = #{bgColor}, note = #{note}
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int updateEvent(@Param("userId") Long userId,
                    @Param("id") Long id,
                    @Param("title") String title,
                    @Param("eventDate") LocalDate eventDate,
                    @Param("repeatYearly") int repeatYearly,
                    @Param("remindDays") Integer remindDays,
                    @Param("icon") String icon,
                    @Param("bgColor") String bgColor,
                    @Param("note") String note);

    @Update("""
            UPDATE calendar_event SET deleted = 1
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    int deleteEvent(@Param("userId") Long userId, @Param("id") Long id);

    // ---------------- FR-15 / FR-16 睡眠 ----------------

    @Insert("""
            INSERT INTO sleep_log
                (user_id, sleep_date, bed_time, sleep_time, wake_time, duration_min,
                 awaken_min, latency_min, efficiency, quality, note, created_at)
            VALUES (#{userId}, #{sleepDate}, #{bedTime}, #{sleepTime}, #{wakeTime}, #{durationMin},
                    #{awakenMin}, #{latencyMin}, #{efficiency}, #{quality}, #{note}, NOW(3))
            ON DUPLICATE KEY UPDATE
                bed_time = VALUES(bed_time), sleep_time = VALUES(sleep_time),
                wake_time = VALUES(wake_time), duration_min = VALUES(duration_min),
                awaken_min = VALUES(awaken_min), latency_min = VALUES(latency_min),
                efficiency = VALUES(efficiency), quality = VALUES(quality), note = VALUES(note)
            """)
    int upsertSleep(@Param("userId") Long userId,
                    @Param("sleepDate") LocalDate sleepDate,
                    @Param("bedTime") LocalDateTime bedTime,
                    @Param("sleepTime") LocalDateTime sleepTime,
                    @Param("wakeTime") LocalDateTime wakeTime,
                    @Param("durationMin") int durationMin,
                    @Param("awakenMin") int awakenMin,
                    @Param("latencyMin") int latencyMin,
                    @Param("efficiency") double efficiency,
                    @Param("quality") Integer quality,
                    @Param("note") String note);

    @Select("""
            SELECT id, sleep_date, bed_time, sleep_time, wake_time, duration_min,
                   awaken_min, latency_min, efficiency, quality, note
            FROM sleep_log
            WHERE user_id = #{userId} AND deleted = 0
              AND sleep_date BETWEEN #{from} AND #{to}
            ORDER BY sleep_date DESC
            """)
    List<Map<String, Object>> selectSleep(@Param("userId") Long userId,
                                          @Param("from") LocalDate from,
                                          @Param("to") LocalDate to);

    @Select("""
            SELECT efficiency FROM sleep_log
            WHERE user_id = #{userId} AND deleted = 0
            ORDER BY sleep_date DESC LIMIT #{limit}
            """)
    List<Double> recentEfficiency(@Param("userId") Long userId, @Param("limit") int limit);

    // ---------------- FR-17 快速打卡 ----------------

    @Insert("""
            INSERT INTO checkin_record (user_id, checkin_date, mood_score, created_at)
            VALUES (#{userId}, #{date}, #{moodScore}, NOW(3))
            ON DUPLICATE KEY UPDATE mood_score = VALUES(mood_score)
            """)
    int upsertCheckin(@Param("userId") Long userId,
                      @Param("date") LocalDate date,
                      @Param("moodScore") Integer moodScore);

    @Select("""
            SELECT checkin_date AS d, mood_score AS score FROM checkin_record
            WHERE user_id = #{userId} AND checkin_date BETWEEN #{from} AND #{to}
            ORDER BY checkin_date
            """)
    List<Map<String, Object>> selectCheckins(@Param("userId") Long userId,
                                             @Param("from") LocalDate from,
                                             @Param("to") LocalDate to);

    @Select("""
            SELECT DISTINCT checkin_date FROM checkin_record
            WHERE user_id = #{userId} ORDER BY checkin_date DESC LIMIT 400
            """)
    List<LocalDate> checkinDates(@Param("userId") Long userId);

    // ---------------- FR-14 附件 ----------------

    @Insert("""
            INSERT INTO diary_attachment
                (diary_id, user_id, owner_type, owner_id, file_name, file_key,
                 file_size, mime_type, duration_sec, created_at)
            VALUES (#{diaryId}, #{userId}, #{ownerType}, #{ownerId}, #{fileName}, #{fileKey},
                    #{fileSize}, #{mimeType}, #{durationSec}, NOW(3))
            """)
    int insertAttachment(@Param("diaryId") Long diaryId,
                         @Param("userId") Long userId,
                         @Param("ownerType") String ownerType,
                         @Param("ownerId") Long ownerId,
                         @Param("fileName") String fileName,
                         @Param("fileKey") String fileKey,
                         @Param("fileSize") long fileSize,
                         @Param("mimeType") String mimeType,
                         @Param("durationSec") Integer durationSec);

    @Select("""
            SELECT id, owner_type, owner_id, file_name, file_key, file_size, mime_type,
                   duration_sec, created_at
            FROM diary_attachment
            WHERE user_id = #{userId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
              AND deleted = 0
            ORDER BY id
            """)
    List<Map<String, Object>> selectAttachments(@Param("userId") Long userId,
                                                @Param("ownerType") String ownerType,
                                                @Param("ownerId") Long ownerId);

    @Select("""
            SELECT COUNT(*) FROM diary_attachment
            WHERE user_id = #{userId} AND owner_type = #{ownerType} AND owner_id = #{ownerId}
              AND deleted = 0
            """)
    int countAttachments(@Param("userId") Long userId,
                         @Param("ownerType") String ownerType,
                         @Param("ownerId") Long ownerId);

    @Select("""
            SELECT id, user_id, file_name, file_key, file_size, mime_type
            FROM diary_attachment
            WHERE id = #{id} AND user_id = #{userId} AND deleted = 0
            """)
    Map<String, Object> selectAttachment(@Param("userId") Long userId, @Param("id") Long id);

    @Update("""
            UPDATE diary_attachment SET deleted = 1 WHERE id = #{id} AND user_id = #{userId}
            """)
    int deleteAttachment(@Param("userId") Long userId, @Param("id") Long id);

    // ---------------- FR-40 仪表盘扩项（待办行为） ----------------

    @Select("""
            SELECT id, title, planned_at, difficulty, activity_type
            FROM activity_plan
            WHERE user_id = #{userId} AND deleted = 0 AND completed = 0
            ORDER BY planned_at IS NULL, planned_at LIMIT 5
            """)
    List<Map<String, Object>> pendingActivities(@Param("userId") Long userId);
}
