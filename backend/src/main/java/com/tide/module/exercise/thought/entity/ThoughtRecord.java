package com.tide.module.exercise.thought.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 七栏思维记录（FR-19），对应 {@code thought_record} 表。
 *
 * <p><b>「七栏」按需求书 FR-19 的顺序落到表上</b>：
 * <pre>
 *   ① 情境       situation
 *   ② 自动思维   auto_thought
 *   ③ 情绪及强度 ← 不在这张表，在 emotion_item（一行一种情绪，带前后强度）
 *   ④ 支持证据   evidence_for
 *   ⑤ 反对证据   evidence_against
 *   ⑥ 认知扭曲   distortion_codes
 *   ⑦ 平衡思维   alternative
 *   附加：来源 source、发生时间 occurred_at
 * </pre>
 *
 * <p>注意 ⑥ 和 ⑦ 的位置：需求书把「认知扭曲」放在第 6 栏、「平衡思维」放第 7 栏。
 * 早期版本的注释把 outcome 当成第 7 栏是错的——outcome 是需求书之外的补充，
 * 界面上必须按 ①~⑦ 的顺序呈现，否则用户会对不上教程里的说法。
 *
 * <p>为什么情绪单独一张表而不是存成 JSON 或逗号分隔：
 * 一条记录常同时有「焦虑 80 + 自责 60」，而情绪强度是做前后对比的关键指标——
 * 「想完之后焦虑从 80 降到 45」才是有效的证据。
 * 存 JSON 可以读，但要统计「哪种情绪最常和哪种扭曲一起出现」就得在应用层
 * 把 JSON 全解出来，跨用户更没法算。拆表是一次性的设计成本，换的是任意聚合能力。
 *
 * <p><b>{@code distortionCodes} 存逗号分隔的编码</b>，看似违反范式，这里是有意的：
 * 命中的扭曲是「这条记录写下时的判定快照」。若做关联表，字典一改历史就跟着变，
 * 用户会看到「三个月前我标的是过度概括，今天打开变成心理过滤了」。
 */
@Data
public class ThoughtRecord {

    private Long id;
    private Long userId;

    /** ① 情境：发生了什么事。只写事实，不写解读——CBT 的第一步要求 */
    private String situation;

    /**
     * ② 自动思维：当时脑子里冒出的第一句话。
     *
     * <p>这是整份记录的核心，后面四栏都在检验它。
     * 但需求书 FR-19 的规则是「情境或自动思维<b>至少填一项</b>」，
     * 不是两项都必填——有人只想记下那句话，说不出场景。
     */
    private String autoThought;

    /** ④ 支持这个想法的证据。用户往往只想得到这一栏 */
    private String evidenceFor;

    /** ⑤ 不支持的证据。这一栏最难写，也最有价值 */
    private String evidenceAgainst;

    /** ⑦ 平衡思维：一个更准确的说法。不是「往好处想」，是「更站得住的说法」 */
    private String alternative;

    /** 需求书之外补充的第 8 栏：想完之后感觉如何。与 emotion_item 的前后强度互补 */
    private String outcome;

    /** ⑥ 命中的认知扭曲编码，逗号分隔，如 {@code allornothing,filter} */
    private String distortionCodes;

    /** 是否由 AI 建议过扭曲类型。用户手动选的记 0 */
    private Integer aiSuggested;

    /** 来源：USER 用户自己写 / TEMPLATE 从场景模板开始 / AI AI 辅助过 */
    private String source;

    /**
     * 事情实际发生的时间。
     *
     * <p>与 {@code createdAt} 区分：createdAt 是写入时间。
     * 「昨晚的事今早才写」这条记录该落在昨天还是今天，趋势图上的位置完全不同。
     * 为空表示用户没填，此时前端与统计按 createdAt 处理。
     */
    private java.time.LocalDateTime occurredAt;

    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;

    private Integer deleted;
    private Integer version;
}
