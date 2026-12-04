package com.tide.module.exercise.thought.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 七栏思维记录出参（FR-19）。
 *
 * <p>字段名按需求书 ①~⑦ 的顺序排列，前端渲染时直接照这个顺序走，
 * 不需要在组件里再记一遍「第几栏是哪栏」。
 *
 * <p>{@code filledCount} 让「写到一半」成为一个被承认的合法状态：
 * 用户下次回来能接着写，而不是面对一条看起来「没写完所以像废稿」的记录。
 */
@Data
public class ThoughtRecordVO {

    private Long id;

    /** ① 情境 */
    private String situation;

    /** ② 自动思维 */
    private String autoThought;

    /** ③ 情绪及强度 */
    private List<EmotionVO> emotions;

    /** ④ 支持证据 */
    private String evidenceFor;

    /** ⑤ 反对证据 */
    private String evidenceAgainst;

    /** ⑥ 认知扭曲 */
    private List<DistortionVO> distortions;

    /** ⑦ 平衡思维 */
    private String alternative;

    /** 第 8 栏（需求书外补充）：想完之后感觉如何 */
    private String outcome;

    /** 是否采纳过 AI 建议 */
    private Boolean aiSuggested;

    /** 来源：USER / TEMPLATE / AI */
    private String source;

    /** 事情发生的时间；为空表示没填，按 createdAt 处理 */
    private LocalDateTime occurredAt;

    /** 已填写栏数，0~7（七栏口径，不含 outcome） */
    private Integer filledCount;

    /**
     * 情绪强度的整体变化。
     *
     * <p>所有带前后值的情绪，前均值减后均值。
     * 为 null 表示还没有任何一条填了后强度——此时不该显示「下降了 0 分」，
     * 那会让用户以为没效果，实际是还没测。
     */
    private Integer intensityDrop;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 乐观锁版本，编辑时要原样带回 */
    private Integer version;

    @Data
    public static class EmotionVO {
        private String name;
        private Integer intensity;
        /** 练习后强度，null 表示未回访填写 */
        private Integer intensityAfter;
    }

    /**
     * 扭曲标签。
     *
     * <p>带 {@code definition} 与 {@code practice}：用户翻开三个月前的记录时，
     * 未必记得「心理过滤」是什么意思。把定义和一个小练习一起带回来，
     * 这条记录才有复习价值，而不只是一份存档。
     */
    @Data
    public static class DistortionVO {
        private String code;
        private String name;
        private String definition;
        private String example;
        private String practice;
        private List<String> questions;
    }
}
