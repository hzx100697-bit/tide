package com.tide.module.minor.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.minor.service.MinorService;
import jakarta.servlet.http.HttpServletRequest;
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

/** 未成年人守护与家长监护（FR-43/45/53/54/55）。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MinorController {

    private final MinorService service;

    @GetMapping("/minor/status")
    public ApiResponse<Map<String, Object>> status() {
        return ApiResponse.ok(service.status(UserContextHolder.requireUserId()));
    }

    /** 心跳：前端每分钟上报一次活跃时长 */
    @PostMapping("/minor/heartbeat")
    public ApiResponse<Map<String, Object>> heartbeat(@RequestBody(required = false) Map<String, Object> body) {
        Integer minutes = body == null || body.get("minutes") == null ? 1
                : ((Number) body.get("minutes")).intValue();
        return ApiResponse.ok(service.heartbeat(UserContextHolder.requireUserId(), minutes));
    }

    @PostMapping("/minor/bind-code")
    public ApiResponse<Map<String, Object>> bindCode() {
        return ApiResponse.ok(service.createBindCode(UserContextHolder.requireUserId()));
    }

    @PostMapping("/guardian/bind")
    public ApiResponse<Map<String, Object>> bind(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.requestBind(UserContextHolder.requireUserId(),
                body.get("code"), body.get("relation")));
    }

    @PostMapping("/guardian/bind/{id}/confirm")
    public ApiResponse<Map<String, Object>> confirm(@PathVariable Long id) {
        return ApiResponse.ok(service.confirmBind(UserContextHolder.requireUserId(), id));
    }

    @GetMapping("/guardian/bindings")
    public ApiResponse<Map<String, Object>> bindings() {
        return ApiResponse.ok(service.bindings(UserContextHolder.requireUserId()));
    }

    @DeleteMapping("/guardian/bindings/{id}")
    public ApiResponse<Void> revoke(@PathVariable Long id) {
        service.revoke(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    /** FR-54 家长查看概况：只返回状态，不含任何文本内容 */
    @GetMapping("/guardian/children/{childId}/overview")
    public ApiResponse<Map<String, Object>> overview(@PathVariable Long childId,
                                                     HttpServletRequest req) {
        String ip = req.getHeader("X-Forwarded-For") == null
                ? req.getRemoteAddr() : req.getHeader("X-Forwarded-For").split(",")[0].trim();
        return ApiResponse.ok(service.overview(UserContextHolder.requireUserId(), childId, ip));
    }

    /** 家长调整孩子每日时长上限 */
    @PutMapping("/guardian/children/{childId}/limit")
    public ApiResponse<Map<String, Object>> setLimit(@PathVariable Long childId,
                                                     @RequestBody Map<String, Object> body) {
        int minutes = body.get("dailyLimitMin") == null ? 40
                : ((Number) body.get("dailyLimitMin")).intValue();
        return ApiResponse.ok(service.setDailyLimit(UserContextHolder.requireUserId(), childId, minutes));
    }

    // ---------------- FR-55 申诉 ----------------

    @PostMapping("/appeals")
    public ApiResponse<Map<String, Object>> appeal(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.submitAppeal(UserContextHolder.requireUserId(), body));
    }

    @GetMapping("/appeals")
    public ApiResponse<List<Map<String, Object>>> appeals() {
        return ApiResponse.ok(service.appeals(UserContextHolder.requireUserId()));
    }
}
