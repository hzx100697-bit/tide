package com.tide.module.assessment.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 量表的几种出参形状。
 *
 * <p>拆成三个而不是一个大对象：列表页不需要题目（60 道题塞进列表会拖慢首屏），
 * 答题页不需要分级说明。让每个接口只返回它要用的东西。
 */
public class AssessmentVOs {

    /** 量表列表项：只有卡片上要显示的信息 */
    @Data
    public static class ScaleSummaryVO {
        private String code;
        private String name;
        private String category;
        private String categoryLabel;
        private String description;
        private Integer itemCount;
        /** 预计用时（分钟），由题数推算，见 Service */
        private Integer estimatedMinutes;
        /** 本量表的免责声明，列表页也要能预览一句 */
        private String disclaimer;
    }

    /** 量表详情：题目与选项，供答题页渲染 */
    @Data
    public static class ScaleDetailVO {
        private String code;
        private String name;
        private String category;
        private String categoryLabel;
        private String description;
        private Integer itemCount;
        private String disclaimer;
        private List<QuestionVO> questions;
        /** 是否有未提交的草稿。有的话前端直接续答，不用重新开始 */
        private Long draftAssessmentId;
        /** 上次提交距今的天数，用于 FR-32 的「间隔过短」提示 */
        private Long daysSinceLastSubmit;
        /** 间隔过短的提示文案，为空表示不必提示 */
        private String intervalWarning;
    }

    /**
     * 一道题。
     *
     * <p>选项不带 {@code dim}/{@code pole}：这两个字段是计分内部用的，
     * 前端拿到只会增加理解成本，甚至可能写出依赖它的渲染逻辑。
     */
    @Data
    public static class QuestionVO {
        private Integer no;
        private String text;
        private List<OptionVO> options;
    }

    @Data
    public static class OptionVO {
        private String text;
        private Integer value;
    }

    /** 一次测评（答题中） */
    @Data
    public static class AssessmentVO {
        private Long id;
        private String scaleCode;
        private String scaleName;
        private String status;
        private Integer itemCount;
        private Integer answeredCount;
        /** 已作答的 题号 → 值，供续答时回填 */
        private Map<Integer, Integer> answers;
        private String startedAt;
        private String submittedAt;
    }
}
