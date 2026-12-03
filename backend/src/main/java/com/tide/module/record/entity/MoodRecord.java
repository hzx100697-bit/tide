package com.tide.module.record.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 每日心情记录，对应 mood_record 表（6.2 节）。
 *
 * <p>唯一键 {@code uk_user_date(user_id, record_date, deleted)} 保证「一天一条主记录」。
 * 把 {@code deleted} 放进唯一键是必要的：软删除后同日可再建一条，
 * 若唯一键只含前两列，删除后重建会失败（见 6.3 节索引设计）。
 */
@Data
public class MoodRecord {

    private Long id;
    private Long userId;
    private LocalDate recordDate;

    /** 1~10，1 最低 10 最高 */
    private Integer moodScore;

    /** 1~10 感受强度，与分数独立：低分低强度是「淡淡的低落」，低分高强度是「很崩」 */
    private Integer intensity;

    private String note;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 软删除标记，不返回前端 */
    private Integer deleted;

    /** 乐观锁版本号，不返回前端 */
    private Integer version;
}
