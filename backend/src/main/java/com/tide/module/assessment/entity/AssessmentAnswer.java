package com.tide.module.assessment.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 逐题作答，对应 {@code assessment_answer} 表。
 *
 * <p><b>为什么每题存一行，而不是把整份答案存成一个 JSON 列</b>：
 * 「各题得分随时间的变化」是测评产品最有价值的分析维度之一，
 * 比如「你的第 9 题连续三次都是 1 分以上」。存 JSON 每次都要全量取出再解，
 * 而且没法在 SQL 层做任何聚合。这张表是量最大的一张（设计书估算 3000 万行），
 * 但查询模式单一，索引就够了。
 *
 * <p>唯一键 {@code (assessment_id, item_no)} 保证同一题不会被写两次——
 * 续答时前端重发整份答案，靠这个键做 UPSERT，而不是先删后插。
 */
@Data
public class AssessmentAnswer {

    private Long id;
    private Long assessmentId;

    /** 题号，从 1 开始，与 items_json 里的 no 对应 */
    private Integer itemNo;

    /**
     * 作答值。
     *
     * <p>SUM 型是 0~3 的原始分；DIMENSION 型是选项下标 0/1；
     * 其他是选项上配置的 value。具体语义由量表配置决定，
     * 所以这一列不做范围约束——约束写死在代码里会让新量表必须改代码。
     */
    private Integer answerValue;

    private LocalDateTime createdAt;
}
