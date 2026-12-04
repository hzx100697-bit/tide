package com.tide.module.assessment.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.assessment.dto.SaveAnswersDTO;
import com.tide.module.assessment.dto.StartAssessmentDTO;
import com.tide.module.assessment.service.AssessmentService;
import com.tide.module.assessment.vo.AssessmentResultVO;
import com.tide.module.assessment.vo.AssessmentVOs;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 测评接口（FR-24 ~ FR-32）。
 *
 * <p>路径严格对齐《系统设计说明书》附录 A.5。
 *
 * <p>年龄分组从 ThreadLocal 取而不是从请求参数取：
 * 让调用方自己声明年龄，等于把「未成年人保护」的开关交给了调用方。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AssessmentController {

    private final AssessmentService assessmentService;

    /** 可用量表列表。按年龄分组过滤（未满 14 岁不显示需要 14 岁以上的量表） */
    @GetMapping("/scales")
    public ApiResponse<List<AssessmentVOs.ScaleSummaryVO>> scales() {
        return ApiResponse.ok(assessmentService.scales(UserContextHolder.ageGroup()));
    }

    /** 量表题目与选项，同时带回草稿与「间隔过短」提示 */
    @GetMapping("/scales/{code}")
    public ApiResponse<AssessmentVOs.ScaleDetailVO> scale(@PathVariable String code) {
        return ApiResponse.ok(assessmentService.scaleDetail(
                code, UserContextHolder.requireUserId(),
                UserContextHolder.ageGroup()));
    }

    /** 开始一次测评 */
    @PostMapping("/assessments")
    public ApiResponse<AssessmentVOs.AssessmentVO> start(
            @Valid @RequestBody StartAssessmentDTO dto) {
        return ApiResponse.ok(
                assessmentService.start(UserContextHolder.requireUserId(), dto.getScaleCode()));
    }

    /**
     * 保存作答，支持中断续答。
     *
     * <p>用 PATCH 而不是 PUT：语义是「更新这次测评里的作答集合」，
     * 不是「用这份答案替换整个测评」。整份重发靠唯一键做 UPSERT，天然幂等。
     */
    @PatchMapping("/assessments/{id}/answers")
    public ApiResponse<AssessmentVOs.AssessmentVO> saveAnswers(
            @PathVariable Long id, @Valid @RequestBody SaveAnswersDTO dto) {
        return ApiResponse.ok(
                assessmentService.saveAnswers(UserContextHolder.requireUserId(), id, dto));
    }

    /** 提交并计分 */
    @PostMapping("/assessments/{id}/submit")
    public ApiResponse<AssessmentResultVO> submit(@PathVariable Long id) {
        return ApiResponse.ok(assessmentService.submit(
                UserContextHolder.requireUserId(), id,
                UserContextHolder.ageGroup()));
    }

    /** 结果与解读（FR-31） */
    @GetMapping("/assessments/{id}/result")
    public ApiResponse<AssessmentResultVO> result(@PathVariable Long id) {
        return ApiResponse.ok(assessmentService.result(
                UserContextHolder.requireUserId(), id,
                UserContextHolder.ageGroup()));
    }

    /** 历史记录（FR-32） */
    @GetMapping("/assessments/history")
    public ApiResponse<List<AssessmentResultVO>> history(
            @RequestParam(required = false) String scaleCode,
            @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(
                assessmentService.history(UserContextHolder.requireUserId(), scaleCode, limit));
    }

    /** 同一量表的趋势折线数据（FR-32） */
    @GetMapping("/assessments/trend")
    public ApiResponse<List<Map<String, Object>>> trend(
            @RequestParam String scaleCode,
            @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(
                assessmentService.trend(UserContextHolder.requireUserId(), scaleCode, limit));
    }
}
