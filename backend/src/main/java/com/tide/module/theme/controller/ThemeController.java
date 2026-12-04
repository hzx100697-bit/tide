package com.tide.module.theme.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.theme.service.ThemeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 主题与外观（FR-60~64）。
 *
 * <p>{@code /themes} 与 {@code /wallpapers} 在鉴权白名单里：
 * 登录页与首次进入需要先渲染主题，否则会出现「先白屏再变彩色」。
 * 两者都只是静态公共资源，不含用户数据。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ThemeController {

    private final ThemeService service;

    @GetMapping("/themes")
    public ApiResponse<List<Map<String, Object>>> themes() {
        return ApiResponse.ok(service.groupedPresets());
    }

    @GetMapping("/wallpapers")
    public ApiResponse<List<Map<String, Object>>> wallpapers() {
        // 未登录时按免费档返回；登录后按会员状态过滤
        boolean vip = UserContextHolder.isVip();
        return ApiResponse.ok(service.wallpapers(vip));
    }

    @GetMapping("/theme/current")
    public ApiResponse<Map<String, Object>> current() {
        return ApiResponse.ok(service.current(UserContextHolder.requireUserId()));
    }

    @PutMapping("/theme/current")
    public ApiResponse<Map<String, Object>> save(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.save(UserContextHolder.requireUserId(), body));
    }

    @GetMapping("/theme/palettes")
    public ApiResponse<List<Map<String, Object>>> palettes() {
        return ApiResponse.ok(service.palettes(UserContextHolder.requireUserId()));
    }

    @PostMapping("/theme/palettes")
    public ApiResponse<Map<String, Object>> createPalette(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.savePalette(UserContextHolder.requireUserId(), null, body));
    }

    @PutMapping("/theme/palettes/{id}")
    public ApiResponse<Map<String, Object>> updatePalette(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.savePalette(UserContextHolder.requireUserId(), id, body));
    }

    @DeleteMapping("/theme/palettes/{id}")
    public ApiResponse<Void> deletePalette(@PathVariable Long id) {
        service.deletePalette(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    @GetMapping("/theme/palettes/{id}/export")
    public ApiResponse<Map<String, Object>> exportPalette(@PathVariable Long id) {
        return ApiResponse.ok(service.exportPalette(UserContextHolder.requireUserId(), id));
    }

    @PostMapping("/theme/palettes/import")
    public ApiResponse<Map<String, Object>> importPalette(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.importPalette(body));
    }
}
