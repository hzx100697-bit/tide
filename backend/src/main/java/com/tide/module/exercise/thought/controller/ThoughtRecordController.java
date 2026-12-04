package com.tide.module.exercise.thought.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.PageResult;
import com.tide.module.exercise.thought.ai.DistortionDetectService;
import com.tide.module.exercise.thought.dto.ThoughtRecordCreateDTO;
import com.tide.module.exercise.thought.service.ThoughtRecordService;
import com.tide.module.exercise.thought.vo.ThoughtRecordVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 七栏思维记录接口（FR-19）与 AI 扭曲识别（FR-20）。
 *
 * <p>路径与权限严格对齐《系统设计说明书》附录 A.4：
 * <pre>
 *   POST /thought-records              新建
 *   PUT  /thought-records/{id}         修改（归属）
 *   GET  /thought-records/{id}         详情（归属）
 *   GET  /thought-records              列表（分页）
 *   POST /thought-records/{id}/analyze AI 识别扭曲（计配额）
 *   GET  /distortions                  扭曲学习库
 *   GET  /distortions/{code}           单个扭曲
 * </pre>
 *
 * <p>userId 一律从 ThreadLocal 取。这里的数据比心情记录更敏感——
 * 它包含「我当时在想什么」，一旦越权可读，等于直接看到别人的内心独白。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ThoughtRecordController {

    private final ThoughtRecordService thoughtRecordService;
    private final DistortionDetectService distortionDetectService;

    @PostMapping("/thought-records")
    public ApiResponse<ThoughtRecordVO> create(@Valid @RequestBody ThoughtRecordCreateDTO dto) {
        return ApiResponse.ok(thoughtRecordService.create(UserContextHolder.requireUserId(), dto));
    }

    @PutMapping("/thought-records/{id}")
    public ApiResponse<ThoughtRecordVO> update(@PathVariable Long id,
                                               @Valid @RequestBody ThoughtRecordCreateDTO dto) {
        return ApiResponse.ok(
                thoughtRecordService.update(UserContextHolder.requireUserId(), id, dto));
    }

    @GetMapping("/thought-records")
    public ApiResponse<PageResult<ThoughtRecordVO>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(
                thoughtRecordService.page(UserContextHolder.requireUserId(), page, size));
    }

    @GetMapping("/thought-records/{id}")
    public ApiResponse<ThoughtRecordVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(thoughtRecordService.detail(UserContextHolder.requireUserId(), id));
    }

    @DeleteMapping("/thought-records/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        thoughtRecordService.delete(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    /**
     * 分析一条已保存的记录，返回扭曲候选、温和反馈、替代表述与反对证据方向（FR-20）。
     *
     * <p><b>本接口不会因为 AI 不可用而失败</b>：模型挂了会自动回落到本地规则，
     * 返回 {@code source=RULE} 并在 {@code notice} 里说明。
     * 所以前端不需要为它单独写一套降级界面——正常渲染即可，
     * 只在 notice 非空时多显示一行小字。这正是 FR-19 异常栏
     * 「AI 分析失败降级为手动勾选」的实现方式。
     */
    @PostMapping("/thought-records/{id}/analyze")
    public ApiResponse<DistortionDetectService.AnalysisResult> analyze(@PathVariable Long id) {
        return ApiResponse.ok(distortionDetectService.analyze(
                UserContextHolder.requireUserId(), id, UserContextHolder.isVip()));
    }

    /** 认知扭曲学习库（FR-21）：10 类全量，含定义、例句、练习与 3 个自查问句 */
    @GetMapping("/distortions")
    public ApiResponse<java.util.List<ThoughtRecordVO.DistortionVO>> distortions() {
        return ApiResponse.ok(thoughtRecordService.distortionLibrary());
    }

    @GetMapping("/distortions/{code}")
    public ApiResponse<ThoughtRecordVO.DistortionVO> distortion(@PathVariable String code) {
        return ApiResponse.ok(thoughtRecordService.distortionDetail(code));
    }
}
