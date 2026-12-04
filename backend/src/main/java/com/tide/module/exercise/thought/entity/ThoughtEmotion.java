package com.tide.module.exercise.thought.entity;

import lombok.Data;

/**
 * 思维记录下的情绪条目（FR-19 第 3 栏），对应 {@code emotion_item} 表。
 *
 * <p><b>为什么有前后两个强度</b>：
 * 需求书 FR-19 的「附加」字段写明要记「情绪前后强度」。
 * 这不是多余的一列——它是整个 CBT 练习唯一能拿出的量化收益：
 * 「焦虑 80 → 45」是用户第二天还会再来的理由（需求书 2.3 节价值锚点）。
 * 只记一个强度的话，做完练习什么都证明不了。
 *
 * <p>后强度为空表示<b>用户还没回头补</b>，不是 0。
 * 「没测」和「降到没有了」在趋势图上必须区分，否则会把未回访误算成显著改善。
 */
@Data
public class ThoughtEmotion {

    private Long id;
    private Long thoughtRecordId;

    /** 情绪名，如「焦虑」。存文本而非字典 id，允许用户写字典外的词 */
    private String emotionName;

    /** 练习前的强度 0~100 */
    private Integer intensity;

    /** 练习后的强度 0~100；null 表示未回头补 */
    private Integer intensityAfter;
}
