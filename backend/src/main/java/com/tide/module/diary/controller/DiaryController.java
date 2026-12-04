package com.tide.module.diary.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.PageResult;
import com.tide.module.diary.dto.DiarySaveDTO;
import com.tide.module.diary.service.DiaryService;
import com.tide.module.diary.vo.DiaryVOs;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 日记接口（FR-13）。
 *
 * <p>路径对齐设计书 A.3 的记录板块：{@code /diary-entries}。
 *
 * <p>没有单独的「自动保存」接口：自动保存就是 {@code PUT /diary-entries/{id}}
 * 带 {@code autoSave=true}。多开一个接口意味着多一套权限校验与状态判断，
 * 而它们的逻辑完全一样。
 */
@RestController
@RequestMapping("/api/v1/diary-entries")
@RequiredArgsConstructor
public class DiaryController {

    private final DiaryService diaryService;

    /** 新建。编辑器首次打开时调用，返回的 id 供后续自动保存 */
    @PostMapping
    public ApiResponse<DiaryVOs.DiaryDetailVO> create(@Valid @RequestBody DiarySaveDTO dto) {
        return ApiResponse.ok(diaryService.create(UserContextHolder.requireUserId(), dto));
    }

    @PutMapping("/{id}")
    public ApiResponse<DiaryVOs.DiaryDetailVO> update(@PathVariable Long id,
                                                      @Valid @RequestBody DiarySaveDTO dto) {
        return ApiResponse.ok(diaryService.update(UserContextHolder.requireUserId(), id, dto));
    }

    @GetMapping
    public ApiResponse<PageResult<DiaryVOs.DiarySummaryVO>> page(
            @RequestParam(defaultValue = "PUBLISHED") String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(
                diaryService.page(UserContextHolder.requireUserId(), status, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<DiaryVOs.DiaryDetailVO> detail(@PathVariable Long id) {
        return ApiResponse.ok(diaryService.detail(UserContextHolder.requireUserId(), id));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        diaryService.delete(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    /**
     * 取最近一份草稿。
     *
     * <p>没有草稿时返回 {@code data=null} 而不是 404：前端打开编辑器时
     * 总会问一次「有没有草稿」，404 会被当成错误弹提示，
     * 而「没有草稿」是完全正常的状态。
     */
    @GetMapping("/draft")
    public ApiResponse<DiaryVOs.DiaryDetailVO> latestDraft() {
        return ApiResponse.ok(diaryService.latestDraft(UserContextHolder.requireUserId()));
    }

    /** 编辑器配置：背景预设、表情分组 */
    @GetMapping("/editor-config")
    public ApiResponse<DiaryVOs.EditorConfigVO> editorConfig() {
        return ApiResponse.ok(diaryService.editorConfig(UserContextHolder.requireUserId()));
    }

    /** 日历角标：区间内哪些天有日记（FR-13 / FR-18） */
    @GetMapping("/dates")
    public ApiResponse<List<String>> dates(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(diaryService.datesWithDiary(UserContextHolder.requireUserId(), from, to));
    }
}
