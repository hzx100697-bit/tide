package com.tide.module.record.entity;

import lombok.Data;

/**
 * 情绪字典，对应 emotion_dict 表（FR-09 维度①②）。
 *
 * <p>单表自引用形成两层：{@code parentId == null} 是大类（如「焦虑」），
 * 否则是挂在该大类下的细分词（如「心慌」）。
 *
 * <p>为什么不拆成「大类表 + 细分词表」：两者字段完全一致，
 * 拆开之后「查询两级」要 join、新增一级要改两张表的结构，
 * 而收益仅仅是字段名更贴切。自引用表在树形结构里是标准做法。
 */
@Data
public class EmotionDict {

    private Long id;

    /** NULL 表示这是一个大类，否则指向所属大类 */
    private Long parentId;

    /** 稳定的英文编码，如 {@code ANXIETY}、{@code ANX_PANIC}。前端用它做配色与埋点，不随文案变化 */
    private String code;

    /** 中文展示名，如「焦虑」「心慌」 */
    private String name;

    /**
     * 效价 1~5：1 很不愉快，5 很愉快。对应 Yale Mood Meter 的横轴。
     *
     * <p>这个字段不在页面上展示给用户，它是给 FR-10「情绪色彩混合」用的原料：
     * 两种情绪混合时，需要知道各自在「愉快—不愉快」轴上的位置才能算出混合色。
     * 若只存名字，颜色就只能靠一张硬编码映射表，加一个新词就得改代码。
     */
    private Integer valence;

    /** 唤醒度 1~5：1 很平静，5 很激动。对应 Mood Meter 的纵轴 */
    private Integer arousal;

    private Integer sortNo;

    private Integer enabled;
}
