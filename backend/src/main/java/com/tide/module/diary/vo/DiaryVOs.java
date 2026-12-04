package com.tide.module.diary.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 日记相关的出参形状。
 */
public class DiaryVOs {

    /** 列表项：不返回完整 HTML，列表不渲染富文本 */
    @Data
    public static class DiarySummaryVO {
        private Long id;
        private String title;
        /** 纯文本摘要，由 HTML 剥标签后截断。列表要的是「能认出来是哪篇」 */
        private String excerpt;
        private LocalDate entryDate;
        private String background;
        private String status;
        private Integer wordCount;
        /** 关联当天心情的颜色，供卡片左侧色条 */
        private String moodColorHex;
        /** 关联当天心情的色名 */
        private String moodColorName;
        private String updatedAt;
        /** 最后一次草稿保存时间，仅草稿有 */
        private String draftSavedAt;
    }

    /** 详情：完整 HTML + 关联心情 */
    @Data
    public static class DiaryDetailVO {
        private Long id;
        private String title;
        private String content;
        private LocalDate entryDate;
        private String background;
        private String status;
        private Integer wordCount;
        private Long moodRecordId;
        private String moodColorHex;
        private String moodColorName;
        private String moodEmotionName;
        private String createdAt;
        private String updatedAt;
        private String draftSavedAt;
        /** 乐观锁版本，更新时要带回 */
        private Integer version;
    }

    /** 编辑器需要的静态配置：背景预设与可插入的表情 */
    @Data
    public static class EditorConfigVO {
        private List<Map<String, String>> backgrounds;
        private List<EmojiGroup> emojis;
        /** 今天还没写日记时，是否可以关联今天的心情记录 */
        private Long todayMoodRecordId;
        private String todayMoodColorHex;
    }

    @Data
    public static class EmojiGroup {
        private String name;
        private List<String> items;
    }

    /** 集成到日历 / 仪表盘用 */
    @Data
    public static class DiaryMarkVO {
        @NotBlank
        private String date;
        private boolean hasDiary;
        private String title;
    }
}
