package com.tide.module.profile.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.profile.service.ProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 个人中心与偏好设置（FR-50/57/58/59）。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService service;

    @GetMapping("/profile")
    public ApiResponse<Map<String, Object>> detail() {
        return ApiResponse.ok(service.detail(UserContextHolder.requireUserId()));
    }

    @PutMapping("/profile/nickname")
    public ApiResponse<Map<String, Object>> nickname(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.updateNickname(
                UserContextHolder.requireUserId(), body.get("nickname")));
    }

    @PutMapping("/profile/avatar")
    public ApiResponse<Map<String, Object>> avatar(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.updateAvatar(
                UserContextHolder.requireUserId(), body.get("avatar")));
    }

    @PutMapping("/profile/bio")
    public ApiResponse<Map<String, Object>> bio(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.updateBio(
                UserContextHolder.requireUserId(), body.get("bio")));
    }

    @GetMapping("/account/settings")
    public ApiResponse<Map<String, Object>> settings() {
        return ApiResponse.ok(service.settings(UserContextHolder.requireUserId()));
    }

    @PutMapping("/account/settings")
    public ApiResponse<Map<String, Object>> saveSettings(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.saveSettings(UserContextHolder.requireUserId(), body));
    }
}
