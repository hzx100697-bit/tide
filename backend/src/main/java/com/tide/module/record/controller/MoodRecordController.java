package com.tide.module.record.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.PageResult;
import com.tide.module.record.dto.MoodRecordCreateDTO;
import com.tide.module.record.service.MoodRecordService;
import com.tide.module.record.vo.MoodRecordVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 心情记录接口（附录 A）。
 *
 * <p>userId <b>一律从 ThreadLocal 取，绝不从请求参数取</b>。
 * 若写成 {@code @RequestParam Long userId}，用户改个 URL 就能读别人的记录——
 * 这是最典型、也最容易被忽略的越权入口（8.1 节）。
 * FR-09 每日心情记录
 */
@RestController
@RequestMapping("/api/v1/mood-records")
@RequiredArgsConstructor
public class MoodRecordController {

    private final MoodRecordService moodRecordService;

    @PostMapping
    public ApiResponse<MoodRecordVO> create(@Valid @RequestBody MoodRecordCreateDTO dto) {
        return ApiResponse.ok(moodRecordService.create(UserContextHolder.requireUserId(), dto));
    }

    @GetMapping
    public ApiResponse<PageResult<MoodRecordVO>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(moodRecordService.page(UserContextHolder.requireUserId(), page, size));
    }

    @GetMapping("/recent")
    public ApiResponse<List<MoodRecordVO>> recent(@RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(moodRecordService.recent(UserContextHolder.requireUserId(), days));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        moodRecordService.delete(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }
}
