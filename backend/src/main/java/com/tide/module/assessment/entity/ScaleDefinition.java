package com.tide.module.assessment.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 量表定义（配置），对应 {@code scale_definition} 表。
 *
 * <p><b>题目存在 JSON 列里，而不是单独建一张 scale_item 表</b>。
 * 这是设计书 6.1 节明确的一处合并，判据是「是否总是一起读、一起写」：
 * 题目永远跟着量表整体取，从不单独按题查询，也从不跨量表查题。
 * 拆表换来的是多一次 JOIN 和一套只有插入没有查询的 CRUD。
 *
 * <p>代价也要说清：题目不能按条件检索（比如「找出所有 PHQ-9 的第 3 题」）。
 * 一旦出现这种需求，就得把 JSON 拆表——但目前没有任何一处需要。
 */
@Data
public class ScaleDefinition {

    private Long id;

    /** PHQ9 / GAD7 / PSQI / MBTI / RIASEC / CAREER_ANCHOR / BIG5 */
    private String code;

    private String name;

    /** MENTAL 心理健康 / PERSONALITY 人格 / CAREER 职业 */
    private String category;

    private String description;

    private Integer itemCount;

    /**
     * 计分规则 JSON。
     *
     * <p>type 决定用哪个计分器：
     * SUM（PHQ-9/GAD-7）、COMPONENT（PSQI）、
     * DIMENSION（MBTI）、HOLLAND（RIASEC）、TRAIT（大五/职业锚）。
     */
    private String scoringRule;

    /** 题目与选项 JSON */
    private String itemsJson;

    /**
     * 免责声明。
     *
     * <p>写在表里而不是写在代码里，是为了让「换一个量表就要重写一遍免责声明」
     * 这件事变成一次配置修改。FR-31 要求每个量表结果页都有免责声明，
     * 而不同量表的声明内容确实不同（MBTI 要额外说明学术争议）。
     */
    private String disclaimer;

    /** 最低年龄。未成年人做某些量表不合适 */
    private Integer ageMin;

    private Integer enabled;
    private Integer sortNo;

    private LocalDateTime createdAt;
}
