package com.tide.module.assessment.scoring;

import java.util.List;
import java.util.Map;

/**
 * 计分结果。
 *
 * @param totalScore 总分。不同量表含义不同，见 {@code ScoringService}
 * @param levelCode  分级编码
 * @param levelLabel 分级中文标签
 * @param detail     分项明细，会被序列化成 detailJson 存进 assessment_result
 * @param riskFlag   风险标记。PHQ-9 第 9 题非零即置 1
 */
public record ScoreResult(int totalScore, String levelCode, String levelLabel,
                          Map<String, Object> detail, int riskFlag) {
}
