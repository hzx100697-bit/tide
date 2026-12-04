package com.tide.module.diary.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日记，对应 {@code diary_entry} 表（FR-13）。
 *
 * <p><b>content 存 HTML</b>。需求书要的是所见即所得——字体、颜色、对齐，
 * 这些 Markdown 表达不了。代价是富文本必然带来 XSS 风险，
 * 所以写入前必须过白名单（在 Service 的 {@code sanitize} 里做，不在存储层）。
 *
 * <p><b>草稿与已完成共用一张表</b>，靠 {@code status} 区分。
 * 另一种做法是草稿只存 localStorage，但那样换设备就丢了——
 * 而「写了半篇的日记突然没了」是用户最不能接受的一类数据丢失。
 */
@Data
public class DiaryEntry {

    private Long id;
    private Long userId;

    /** 关联当天的心情记录。可为空——日记不一定从心情记录开始 */
    private Long moodRecordId;

    private String title;

    /** 正文 HTML。存库前已过白名单；读取时不再二次处理，避免列表页反复解析 */
    private String content;

    /** 纸张背景预设键，如 plain / grid / kraft。8~12 种，见前端 DiaryEditor 的 presets */
    private String background;

    /** DRAFT 草稿 / PUBLISHED 已完成 */
    private String status;

    /** 正文字数，写入时算好。列表页要显示，每次现数 HTML 里的字既慢又不准 */
    private Integer wordCount;

    /** 最后一次草稿保存时间。用户看「刚才 21:03 自动保存过」会安心很多 */
    private LocalDateTime draftSavedAt;

    /** 日记所属日期。与 createdAt 区分：可以补写昨天的日记 */
    private LocalDate entryDate;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    private Integer deleted;
    private Integer version;
}
