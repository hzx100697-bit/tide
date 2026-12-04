package com.tide.module.review.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 仪表盘出参（FR-40）。
 *
 * <p>按需求书「内容」一栏逐项对应：今日心情色、连续记录天数、
 * 本周情绪曲线、睡眠效率趋势、最近测评分级、待办行为激活。
 *
 * <p><b>所有可能为空的块都用「列表为空 / 字段为 null」表示，而不是填 0</b>：
 * 新用户第一天没有任何数据，如果睡眠效率显示 0%、曲线显示一条平线，
 * 用户会以为「我的数据很差」，实际是「还没有数据」。
 */
@Data
public class DashboardVO {

    /** 区间天数：7 / 30 / 90 */
    private Integer days;

    /** 今日心情（最新一条）。没有记录时为 null */
    private TodayMood today;

    /**
     * 连续记录天数（FR-42）。
     *
     * <p>口径是「每日任一记录即计」，不是只看心情记录。
     */
    private Integer streak;

    /** 区间内累计记录天数 */
    private Integer recordDays;

    /** 区间内思维记录条数 */
    private Integer thoughtCount;

    /** 区间内日记篇数 */
    private Integer diaryCount;

    /**
     * 每日情绪曲线。
     *
     * <p>只返回有记录的那些天，不补齐空白日期——
     * 补成 0 会让曲线在没记录的日子突然掉到底，看起来像情绪崩溃。
     * 前端按日期定位点，缺口留空即可。
     */
    private List<Map<String, Object>> series;

    /** 最常出现的情绪 Top N */
    private List<EmotionSlice> emotions;

    /** 睡眠效率均值，无数据为 null */
    private Double sleepEfficiency;

    /** 最近各量表的分级（每量表一条） */
    private List<LatestAssessment> assessments;

    /** 待办的行为激活计划 */
    private List<Map<String, Object>> pendingActivities;

    @Data
    public static class TodayMood {
        private Long id;
        private String emotionName;
        private String emotionWord;
        private Integer intensity;
        /** 色值，未选颜色时为 null */
        private String colorHex;
        private String colorName;
        private String slot;
    }

    @Data
    public static class EmotionSlice {
        private String name;
        private Integer count;
        /** 占比 0~100，前端画条形用 */
        private Integer percent;
    }

    @Data
    public static class LatestAssessment {
        private String scaleCode;
        private String scaleName;
        private String levelCode;
        private String levelLabel;
        private Integer totalScore;
        private String date;
        /** 是否心理健康类。仪表盘上两类要分开显示，人格类不该每天盯着看 */
        private Boolean mental;
    }
}
