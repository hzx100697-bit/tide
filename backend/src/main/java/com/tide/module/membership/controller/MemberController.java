package com.tide.module.membership.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.membership.service.MemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 会员订阅（FR-49/65/66/67/68）。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService service;

    /** 套餐与权益对未登录也开放：会员页在登录前就要能看 */
    @GetMapping("/vip/plans")
    public ApiResponse<Map<String, Object>> plans() {
        Long uid = UserContextHolder.get() == null ? null : UserContextHolder.get().getUserId();
        return ApiResponse.ok(service.plans(uid));
    }

    @GetMapping("/vip/features")
    public ApiResponse<List<Map<String, Object>>> features() {
        return ApiResponse.ok(service.features());
    }

    @GetMapping("/vip/status")
    public ApiResponse<Map<String, Object>> status() {
        return ApiResponse.ok(service.status(UserContextHolder.requireUserId()));
    }

    @PostMapping("/vip/orders")
    public ApiResponse<Map<String, Object>> createOrder(@RequestBody Map<String, String> body) {
        return ApiResponse.ok(service.createOrder(
                UserContextHolder.requireUserId(), body.get("planCode")));
    }

    /** 模拟支付。真实支付接入后由回调调用同一段逻辑 */
    @PostMapping("/vip/orders/{orderNo}/pay")
    public ApiResponse<Map<String, Object>> pay(@PathVariable String orderNo,
                                                @RequestBody(required = false) Map<String, String> body) {
        String channel = body == null ? "DEMO" : body.getOrDefault("channel", "DEMO");
        return ApiResponse.ok(service.pay(UserContextHolder.requireUserId(), orderNo, channel));
    }

    @GetMapping("/vip/orders")
    public ApiResponse<List<Map<String, Object>>> orders() {
        return ApiResponse.ok(service.orders(UserContextHolder.requireUserId()));
    }

    @PostMapping("/vip/trial")
    public ApiResponse<Map<String, Object>> trial() {
        return ApiResponse.ok(service.trial(UserContextHolder.requireUserId()));
    }

    // ---------------- FR-68 学生认证 ----------------

    @GetMapping("/student/status")
    public ApiResponse<Map<String, Object>> studentStatus() {
        return ApiResponse.ok(service.studentStatus(UserContextHolder.requireUserId()));
    }

    @PostMapping("/student/verify")
    public ApiResponse<Map<String, Object>> verify(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.verifyStudent(UserContextHolder.requireUserId(), body));
    }
}
