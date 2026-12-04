package com.tide.module.assessment.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 测评结果，对应 {@code assessment_result} 表。
 *
 * <p><b>为什么要存 detailJson 快照，而不是每次读的时候重新算</b>：
 * 题库与计分规则会调整（比如 PSQI 的成分划分修正）。如果结果页每次重算，
 * 用户三个月前那条记录的分级会跟着变——「上次说轻度，这次打开变中度」，
 * 这种前后不一致对一个心理健康应用是致命的。
 * 存快照等于钉住「当时按当时的规则算出来是什么」。
 */
@Data
public class AssessmentResult {

    private Long id;
    private Long assessmentId;
    private Long userId;
    private String scaleCode;

    /**
     * 总分。
     *
     * <p>这个字段对不同量表含义不同，由计分器决定：
     * SUM 类型是原始分总和；COMPONENT 是成分分总和；
     * DIMENSION（MBTI）没有总分概念，存主导极的得分；
     * HOLLAND 存三码得分之和；TRAIT 存最高维度的得分。
     */
    private Integer totalScore;

    /** 分级编码。SUM 型是 NONE/MILD/MODERATE…，MBTI 是类型如 INTJ */
    private String levelCode;

    /** 分级中文标签 */
    private String levelLabel;

    /** 分项明细快照：各成分分、各维度分、条形图数据 */
    private String detailJson;

    /**
     * 风险标记。
     *
     * <p>PHQ-9 第 9 题（自伤念头）任一非零就置 1。
     * 这根标记不参与分级计算，也不影响总分——它必须独立于总分存在，
     * 因为「总分 8 分但第 9 题答了 2 分」的风险高于「总分 15 分但第 9 题为 0」。
     * 把风险摊进总分里，就会被平均值稀释掉。
     */
    private Integer riskFlag;

    private LocalDateTime createdAt;
}
