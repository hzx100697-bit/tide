package com.tide.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时作业（FR-08 / FR-42 / FR-58 / FR-67）。
 *
 * <p>四项都放在一个类里，因为它们都是「低频、单机可跑、失败可重试」的清理与提醒。
 * 一旦需要多实例互斥，再加分布式锁或换成调度平台——
 * 现在引入这些只会让部署复杂而收益为零。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledJobs {

    private final JdbcTemplate jdbc;

    /**
     * FR-08：注销 30 天后物理删除账号。
     *
     * <p>先删业务数据再删账号主体。顺序反了会留下孤儿数据，
     * 而账号已不存在，后续再也无法通过用户维度清理。
     */
    @Scheduled(cron = "0 10 3 * * *")
    public void purgeDeletedAccounts() {
        var ids = jdbc.queryForList("""
                SELECT user_id FROM account_deletion_request
                WHERE state = 'PENDING' AND purge_at <= NOW(3)
                LIMIT 100
                """, Long.class);
        if (ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            try {
                for (String table : new String[]{
                        "mood_record", "mood_color", "diary_entry", "diary_attachment",
                        "calendar_event", "sleep_log", "thought_record", "emotion_item",
                        "activity_plan", "scenario_step", "assessment", "assessment_answer",
                        "assessment_result", "chat_session", "chat_message", "checkin_record",
                        "notification", "custom_palette", "user_theme", "user_setting",
                        "user_profile", "user_identity", "login_device", "password_history",
                        "guardian_binding", "usage_stat", "index_hit", "data_export_request"}) {
                    jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", id);
                }
                jdbc.update("DELETE FROM vip_membership WHERE user_id = ?", id);
                jdbc.update("DELETE FROM vip_order WHERE user_id = ?", id);
                jdbc.update("UPDATE account_deletion_request SET state = 'PURGED' WHERE user_id = ?", id);
                jdbc.update("DELETE FROM user WHERE id = ?", id);
                log.info("账号物理删除完成 userId={}", id);
            } catch (Exception e) {
                log.error("账号物理删除失败 userId={}", id, e);
            }
        }
    }

    /**
     * FR-58 每日记录提醒。
     *
     * <p>只发给「开启了提醒」且「今天还没有任何记录」的用户。
     * 已经记过还提醒，会让人觉得自己被盯着，反而降低依从性。
     * 免打扰时段内不生成（这里在 21:00 生成，晚于默认免打扰开始时间 23:00 之前）。
     */
    @Scheduled(cron = "0 0 21 * * *")
    public void dailyReminder() {
        int n = jdbc.update("""
                INSERT INTO notification (user_id, type, title, content, created_at)
                SELECT s.user_id, 'DAILY', '今天还没记',
                       '花一分钟记一下今天的心情就行，不用写完整。', NOW(3)
                FROM user_setting s
                JOIN user u ON u.id = s.user_id AND u.deleted = 0 AND u.status = 'ACTIVE'
                WHERE s.notify_daily = 1
                  AND NOT (
                    (s.quiet_start <= s.quiet_end AND CURTIME() BETWEEN s.quiet_start AND s.quiet_end)
                    OR (s.quiet_start > s.quiet_end
                        AND (CURTIME() >= s.quiet_start OR CURTIME() <= s.quiet_end))
                  )
                  AND NOT EXISTS (
                    SELECT 1 FROM mood_record m
                    WHERE m.user_id = s.user_id AND m.record_date = CURDATE() AND m.deleted = 0
                  )
                  AND NOT EXISTS (
                    SELECT 1 FROM notification n
                    WHERE n.user_id = s.user_id AND n.type = 'DAILY'
                      AND DATE(n.created_at) = CURDATE()
                  )
                """);
        log.info("每日记录提醒已生成 {} 条", n);
    }

    /**
     * FR-67 会员到期提醒：到期前 3 天与 1 天各一次。
     *
     * <p>按「剩余天数精确匹配」而不是「小于等于 3 天」：
     * 否则每天都会提醒一次，变成骚扰。
     */
    @Scheduled(cron = "0 0 9 * * *")
    public void membershipReminders() {
        int n = jdbc.update("""
                INSERT INTO notification (user_id, type, title, content, created_at)
                SELECT m.user_id, 'SYSTEM', '会员即将到期',
                       CONCAT('你的会员将在 ', DATEDIFF(MAX(m.end_at), CURDATE()), ' 天后到期。到期后不自动扣费。'),
                       NOW(3)
                FROM vip_membership m
                WHERE m.end_at > NOW(3)
                  AND DATEDIFF(m.end_at, CURDATE()) IN (3, 1)
                  AND NOT EXISTS (
                    SELECT 1 FROM notification n
                    WHERE n.user_id = m.user_id AND n.type = 'SYSTEM'
                      AND n.title = '会员即将到期' AND DATE(n.created_at) = CURDATE()
                  )
                GROUP BY m.user_id
                """);
        log.info("会员到期提醒已生成 {} 条", n);
    }

    /** FR-58 周报提醒：每周一 09:00 */
    @Scheduled(cron = "0 0 9 * * MON")
    public void weeklyReminder() {
        int n = jdbc.update("""
                INSERT INTO notification (user_id, type, title, content, created_at)
                SELECT s.user_id, 'WEEKLY', '上周的心情周报已生成',
                       '看看上周的主色调和睡眠变化，一分钟就能读完。', NOW(3)
                FROM user_setting s
                JOIN user u ON u.id = s.user_id AND u.deleted = 0 AND u.status = 'ACTIVE'
                WHERE s.notify_weekly = 1
                """);
        log.info("周报提醒已生成 {} 条", n);
    }
}
