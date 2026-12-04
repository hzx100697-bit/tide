package com.tide.module.auth.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.auth.dto.AccountDTOs;
import com.tide.module.auth.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 账号安全与隐私接口（FR-04/05/07/08/51/57）。
 *
 * <p>与 {@link AuthController} 分开：后者管「进入系统」（注册、登录、登出），
 * 这里管「登录之后对自己的账号做什么」。混在一起会让 AuthController 很快膨胀成全能类。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    // ---------------- FR-04 实名 ----------------

    @PostMapping("/auth/verify")
    public ApiResponse<Map<String, Object>> verify(@Valid @RequestBody AccountDTOs.VerifyRequest dto) {
        return ApiResponse.ok(accountService.verifyRealname(UserContextHolder.requireUserId(), dto));
    }

    @GetMapping("/auth/verify/status")
    public ApiResponse<Map<String, Object>> verifyStatus() {
        return ApiResponse.ok(accountService.verifyStatus(UserContextHolder.requireUserId()));
    }

    // ---------------- FR-05 / FR-51 密码 ----------------

    @PostMapping("/auth/password/forgot")
    public ApiResponse<Void> forgot(@Valid @RequestBody AccountDTOs.ForgotRequest dto) {
        accountService.forgotPassword(dto);
        return ApiResponse.ok();
    }

    /**
     * 改密前给当前账号绑定的手机号发验证码。
     *
     * <p>不要求前端传手机号：库里存的是密文，前端拿不到明文。
     * 响应结构与 {@code /auth/sms} 对齐，开发模式回显 devEcho/devCode。
     */
    @PostMapping("/account/password/code")
    public ApiResponse<Map<String, Object>> passwordCode() {
        String devCode = accountService.sendPasswordCode(UserContextHolder.requireUserId());
        Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("sent", true);
        r.put("devEcho", devCode != null);
        r.put("devCode", devCode);
        r.put("note", "验证码已发送到注册手机号，60 秒内不可重发");
        return ApiResponse.ok(r);
    }

    @PostMapping("/account/password")
    public ApiResponse<Map<String, Object>> changePassword(
            @Valid @RequestBody AccountDTOs.ChangePasswordRequest dto) {
        accountService.changePassword(UserContextHolder.requireUserId(), dto);
        return ApiResponse.ok(Map.of("changed", true, "relogin", true,
                "note", "密码已修改，其它设备的登录状态已失效"));
    }

    // ---------------- FR-07 知情同意 ----------------

    @PostMapping("/consents")
    public ApiResponse<Map<String, Object>> consent(@Valid @RequestBody AccountDTOs.ConsentRequest dto,
                                                    HttpServletRequest req) {
        return ApiResponse.ok(accountService.grantConsent(
                UserContextHolder.requireUserId(), dto, clientIp(req), req.getHeader("User-Agent")));
    }

    @GetMapping("/consents")
    public ApiResponse<Map<String, Object>> consentStatus() {
        return ApiResponse.ok(accountService.consentStatus(UserContextHolder.requireUserId()));
    }

    /** FR-07 未成年：生成给监护人的确认链接（3 天有效、一次性） */
    @PostMapping("/consents/guardian")
    public ApiResponse<Map<String, Object>> requestGuardian(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(accountService.requestGuardianConsent(
                UserContextHolder.requireUserId(), body.get("guardianPhone")));
    }

    /** 监护人本人确认。监护人不是本系统用户，因此该路径匿名开放 */
    @PostMapping("/consents/guardian/confirm")
    public ApiResponse<Map<String, Object>> confirmGuardian(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(accountService.confirmGuardian(body.get("token")));
    }

    // ---------------- FR-57 登录设备 ----------------

    @GetMapping("/account/devices")
    public ApiResponse<List<Map<String, Object>>> devices() {
        return ApiResponse.ok(accountService.devices(UserContextHolder.requireUserId()));
    }

    @DeleteMapping("/account/devices/{id}")
    public ApiResponse<Void> revoke(@PathVariable Long id) {
        accountService.revokeDevice(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    @PostMapping("/account/devices/revoke-others")
    public ApiResponse<Void> revokeOthers(@RequestParam(required = false) Long keepId) {
        accountService.revokeOthers(UserContextHolder.requireUserId(), keepId);
        return ApiResponse.ok();
    }

    // ---------------- FR-08 导出与注销 ----------------

    @PostMapping("/account/export")
    public ApiResponse<Map<String, Object>> export() {
        return ApiResponse.ok(accountService.export(UserContextHolder.requireUserId()));
    }

    @GetMapping("/account/exports")
    public ApiResponse<List<Map<String, Object>>> exports() {
        return ApiResponse.ok(accountService.exports(UserContextHolder.requireUserId()));
    }

    /**
     * 下载导出包。
     *
     * <p>返回二进制而不是 JSON：走统一响应体会把 ZIP 塞进 base64，体积膨胀 33%。
     * 前端用带 Authorization 的 fetch 取 blob，因此这里仍然过拦截器、仍然校验归属。
     */
    @GetMapping("/account/export/{fileName}")
    public ResponseEntity<Resource> download(@PathVariable String fileName) {
        Path path = accountService.exportFile(UserContextHolder.requireUserId(), fileName);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + fileName + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new FileSystemResource(path));
    }

    @PostMapping("/account/deletion")
    public ApiResponse<Map<String, Object>> deletion(@Valid @RequestBody AccountDTOs.DeletionRequest dto) {
        return ApiResponse.ok(accountService.requestDeletion(UserContextHolder.requireUserId(), dto));
    }

    @GetMapping("/account/deletion")
    public ApiResponse<Map<String, Object>> deletionState() {
        return ApiResponse.ok(accountService.deletion(UserContextHolder.requireUserId()));
    }

    @DeleteMapping("/account/deletion")
    public ApiResponse<Void> cancelDeletion() {
        accountService.cancelDeletion(UserContextHolder.requireUserId());
        return ApiResponse.ok();
    }

    private String clientIp(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            // 取第一段：代理链最左端才是真实客户端
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
