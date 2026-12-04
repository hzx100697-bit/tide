package com.tide.module.admin.controller;

import com.tide.common.context.UserContext;
import com.tide.common.context.UserContextHolder;
import com.tide.common.exception.BizException;
import com.tide.common.result.ApiResponse;
import com.tide.common.result.ErrorCode;
import com.tide.module.admin.service.AdminService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 系统管理（FR-46/47/48）。
 *
 * <p>全部接口要求 ADMIN 角色。这里用私有方法检查而不是注解：
 * 只有这一个 Controller 需要，加一层注解 + 切面反而多一个文件。
 * 一旦出现第二个管理端入口，就应抽成 {@code @AdminOnly}。
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService service;

    // ---------------- FR-47 提示词 ----------------

    @GetMapping("/prompts")
    public ApiResponse<List<Map<String, Object>>> prompts(@RequestParam(defaultValue = "CHAT") String scene) {
        requireAdmin();
        return ApiResponse.ok(service.prompts(scene));
    }

    @PostMapping("/prompts")
    public ApiResponse<Map<String, Object>> createPrompt(@RequestBody Map<String, Object> body,
                                                         HttpServletRequest req) {
        return ApiResponse.ok(service.createPrompt(uid(), body, ip(req)));
    }

    @PostMapping("/prompts/{id}/enable")
    public ApiResponse<Map<String, Object>> enablePrompt(@PathVariable Long id,
                                                         @RequestParam String scene,
                                                         HttpServletRequest req) {
        return ApiResponse.ok(service.enablePrompt(uid(), id, scene, ip(req)));
    }

    // ---------------- FR-46 知识库 ----------------

    @GetMapping("/knowledge/bases")
    public ApiResponse<List<Map<String, Object>>> bases() {
        requireAdmin();
        return ApiResponse.ok(service.bases());
    }

    @PostMapping("/knowledge/bases")
    public ApiResponse<Map<String, Object>> createBase(@RequestBody Map<String, String> body,
                                                       HttpServletRequest req) {
        Long id = service.createBase(uid(), body.get("title"), body.get("category"), ip(req));
        return ApiResponse.ok(Map.of("id", id));
    }

    @PutMapping("/knowledge/bases/{id}")
    public ApiResponse<Void> updateBase(@PathVariable Long id,
                                        @RequestBody Map<String, Object> body,
                                        HttpServletRequest req) {
        service.updateBase(uid(), id, (String) body.get("title"),
                (String) body.get("category"), !Boolean.FALSE.equals(body.get("enabled")), ip(req));
        return ApiResponse.ok();
    }

    @DeleteMapping("/knowledge/bases/{id}")
    public ApiResponse<Void> deleteBase(@PathVariable Long id, HttpServletRequest req) {
        service.deleteBase(uid(), id, ip(req));
        return ApiResponse.ok();
    }

    @GetMapping("/knowledge/bases/{id}/chunks")
    public ApiResponse<List<Map<String, Object>>> chunks(@PathVariable Long id) {
        requireAdmin();
        return ApiResponse.ok(service.chunks(id));
    }

    @PostMapping("/knowledge/bases/{id}/chunks")
    public ApiResponse<Void> addChunk(@PathVariable Long id,
                                      @RequestBody Map<String, String> body,
                                      HttpServletRequest req) {
        service.addChunk(uid(), id, body.get("content"), ip(req));
        return ApiResponse.ok();
    }

    @DeleteMapping("/knowledge/chunks/{chunkId}")
    public ApiResponse<Void> deleteChunk(@PathVariable Long chunkId,
                                         @RequestParam Long baseId,
                                         HttpServletRequest req) {
        service.deleteChunk(uid(), chunkId, baseId, ip(req));
        return ApiResponse.ok();
    }

    // ---------------- FR-48 审计 ----------------

    @GetMapping("/audit")
    public ApiResponse<Map<String, Object>> audit(
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        requireAdmin();
        return ApiResponse.ok(service.audit(level, action, parse(from), parse(to)));
    }

    @GetMapping("/audit/export")
    public ResponseEntity<byte[]> exportAudit(
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        requireAdmin();
        String csv = service.exportCsv(level, parse(from), parse(to));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"tide-audit.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------- 审核队列 ----------------

    @GetMapping("/review-queue")
    public ApiResponse<Map<String, Object>> queue() {
        requireAdmin();
        return ApiResponse.ok(service.reviewQueue());
    }

    @PostMapping("/appeals/{id}/review")
    public ApiResponse<Map<String, Object>> reviewAppeal(@PathVariable Long id,
                                                         @RequestBody Map<String, Object> body,
                                                         HttpServletRequest req) {
        return ApiResponse.ok(service.reviewAppeal(uid(), id,
                Boolean.TRUE.equals(body.get("approve")), (String) body.get("note"), ip(req)));
    }

    @PostMapping("/students/{id}/review")
    public ApiResponse<Map<String, Object>> reviewStudent(@PathVariable Long id,
                                                          @RequestBody Map<String, Object> body,
                                                          HttpServletRequest req) {
        return ApiResponse.ok(service.reviewStudent(uid(), id,
                Boolean.TRUE.equals(body.get("approve")), (String) body.get("reason"), ip(req)));
    }

    // ---------------- 工具 ----------------

    private Long uid() {
        requireAdmin();
        return UserContextHolder.requireUserId();
    }

    private void requireAdmin() {
        UserContext ctx = UserContextHolder.get();
        if (ctx == null || ctx.getUserId() == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        if (!"ADMIN".equals(ctx.getRole())) {
            // 不提示「需要管理员」，避免普通用户据此判断后台存在
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
    }

    private static LocalDateTime parse(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.replace(" ", "T"));
        } catch (Exception e) {
            return null;
        }
    }

    private static String ip(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        return xff == null ? req.getRemoteAddr() : xff.split(",")[0].trim();
    }
}
