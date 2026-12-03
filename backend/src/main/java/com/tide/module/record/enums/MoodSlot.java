package com.tide.module.record.enums;

/**
 * 记录时段（FR-09 的「早/中/晚各一次」）。
 *
 * <p>为什么需要这个维度：FR-09 明确「每日可多条」，但唯一键必须有个东西来区分
 * 「同一天的两条」。若用创建时间区分，同一天连点两次提交就会产生两条重复记录；
 * 用一个语义明确的时段，则「早上一次」天然只能有一条。
 *
 * <p>为什么用枚举而不是让前端随便传字符串：时段要参与唯一键，
 * 一旦出现 {@code "morning"} 与 {@code "MORNING"} 两种写法，
 * 数据库会把它们当成两个不同的时段，同一天就能记两份早上。
 *
 * <p>{@link #DAY} 是兜底值：用户不选时段时用，含义是「这一天的整体感受」。
 * 它与早/中/晚互相独立——允许「一条 DAY 概述 + 三条分时段」共存，
 * 因为它们落在不同的唯一键上。
 */
public enum MoodSlot {

    MORNING("早上"),
    NOON("中午"),
    EVENING("晚上"),
    DAY("全天");

    private final String label;

    MoodSlot(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * 按当前时间猜一个默认时段，减少用户点选。
     *
     * <p>边界取 5 点、11 点、18 点：这三条线对应「起床—午间—下班/放学」，
     * 比按 8/12/18 平均切分更贴近真实作息。猜错也无所谓，用户可以改——
     * 这只是一个初始值，不参与任何校验。
     */
    public static MoodSlot guessFromHour(int hour) {
        if (hour >= 5 && hour < 11) {
            return MORNING;
        }
        if (hour >= 11 && hour < 18) {
            return NOON;
        }
        if (hour >= 18) {
            return EVENING;
        }
        // 0~4 点：多数人此刻还没睡，记为晚上更符合直觉，而不是「第二天早上」
        return EVENING;
    }

    /** 解析失败返回 null，由调用方决定报错还是兜底 */
    public static MoodSlot parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (MoodSlot s : values()) {
            if (s.name().equalsIgnoreCase(raw.trim())) {
                return s;
            }
        }
        return null;
    }
}
