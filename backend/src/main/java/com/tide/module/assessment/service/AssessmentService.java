package com.tide.module.assessment.service;

import com.tide.module.assessment.dto.SaveAnswersDTO;
import com.tide.module.assessment.vo.AssessmentResultVO;
import com.tide.module.assessment.vo.AssessmentVOs;

import java.util.List;
import java.util.Map;

public interface AssessmentService {

    /** 可用量表列表，按年龄分组过滤（A.5 GET /scales） */
    List<AssessmentVOs.ScaleSummaryVO> scales(String ageGroup);

    /** 量表题目与选项，同时带回草稿与「间隔过短」提示 */
    AssessmentVOs.ScaleDetailVO scaleDetail(String code, Long userId, String ageGroup);

    /** 开始一次测评。已有草稿时返回草稿，不新建 */
    AssessmentVOs.AssessmentVO start(Long userId, String scaleCode);

    /** 保存作答，支持中断续答 */
    AssessmentVOs.AssessmentVO saveAnswers(Long userId, Long id, SaveAnswersDTO dto);

    /** 提交并计分 */
    AssessmentResultVO submit(Long userId, Long id, String ageGroup);

    /** 读结果。已提交才可读 */
    AssessmentResultVO result(Long userId, Long id, String ageGroup);

    /** 历史记录。scaleCode 为空时返回全部量表的最近若干条 */
    List<AssessmentResultVO> history(Long userId, String scaleCode, int limit);

    /**
     * 同一量表的趋势（FR-32）。
     *
     * @return 按时间正序的点，供折线图直接使用
     */
    List<Map<String, Object>> trend(Long userId, String scaleCode, int limit);
}
