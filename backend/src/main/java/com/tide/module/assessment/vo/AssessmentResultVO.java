package com.tide.module.assessment.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 测评结果出参（FR-31 解读与免责、FR-32 历史趋势）。
 *
 * <p><b>这个 VO 的结构就是为了让页面「不给结论只给解释」</b>：
 * 没有 {@code diagnosis} 字段，没有「你患有」什么，
 * 只有分值、分级、这个分级的含义、局限性和下一步能做什么。
 * FR-31 的禁止行为（不使用「你患有 XX 症」、不给药物建议、不承诺改善效果）
 * 是从数据结构上就堵住的，不是靠写文案时记得。
 */
@Data
public class AssessmentResultVO {

    private Long assessmentId;
    private String scaleCode;
    private String scaleName;

    /** MENTAL / PERSONALITY / CAREER。结果页据此决定用哪种解读口径 */
    private String category;
    private String categoryLabel;

    private Integer totalScore;

    /** 分级编码与标签。职业/人格类量表的「分级」是类型码 */
    private String levelCode;
    private String levelLabel;

    /**
     * 风险标记。PHQ-9 第 9 题非零时为 true。
     * 为 true 时页面必须展示求助资源，且不能被总分高低掩盖。
     */
    private Boolean riskFlag;

    /** 分项明细（成分分、维度条形、雷达数据），结构随量表类型不同 */
    private Map<String, Object> detail;

    /** 得分含义 */
    private String meaning;

    /** 这个分级意味着什么（不含诊断） */
    private String levelExplanation;

    /** 这个量表的局限性 */
    private String limitation;

    /** 建议下一步能做什么 */
    private List<String> nextActions;

    /** 免责声明原文 */
    private String disclaimer;

    /**
     * 未成年人提示。为空表示不需要。
     *
     * <p>FR-31 要求「结果页额外提示：建议与家长或信任的成年人沟通」。
     * 这句话对成年人是多余的，对未成年人可能很重要，所以按年龄分组决定要不要给。
     */
    private String minorNotice;

    /** 历史对比：上一次同量表的总分，首次测评时为 null */
    private Integer previousScore;

    /** 与上次的差值，正数表示升高。没有可比对象时为 null */
    private Integer scoreDelta;

    private String createdAt;
}
