package com.tide.module.ai.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.gateway.quota.QuotaService;
import com.tide.module.ai.dto.ChatSendDTO;
import com.tide.module.ai.service.ChatService;
import com.tide.module.ai.vo.ChatReplyVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI 对话接口（9.3 节，附录 A）。
 *
 * <p>注意接口划分：<b>新建会话与续发消息是两个 URL</b>，
 * 而不是一个 URL 加可选 sessionId。这样前端不必判断「该传 null 还是空串」，
 * 减少一类低级错误。
 * FR-33 AI 陪伴对话
 */
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    /** 配额快照：前端顶部提示条与对话页共用 */
    @GetMapping("/quota")
    public ApiResponse<QuotaService.QuotaSnapshot> quota() {
        return ApiResponse.ok(chatService.quotaOf(UserContextHolder.requireUserId()));
    }

    /** 新建会话并发送第一条消息 */
    @PostMapping("/sessions/chat")
    public ApiResponse<ChatReplyVO> chatNew(@Valid @RequestBody ChatSendDTO dto) {
        return ApiResponse.ok(chatService.send(UserContextHolder.requireUserId(), null, dto));
    }

    /** 在既有会话中继续 */
    @PostMapping("/sessions/{sessionId}/chat")
    public ApiResponse<ChatReplyVO> chat(@PathVariable Long sessionId,
                                        @Valid @RequestBody ChatSendDTO dto) {
        return ApiResponse.ok(chatService.send(UserContextHolder.requireUserId(), sessionId, dto));
    }

    /** 历史消息 */
    @GetMapping("/sessions/{sessionId}/messages")
    public ApiResponse<?> history(@PathVariable Long sessionId) {
        return ApiResponse.ok(chatService.history(UserContextHolder.requireUserId(), sessionId));
    }

    /** 求助资源：危机横幅与安全页共用，独立成接口便于缓存 */
    @GetMapping("/crisis/resources")
    public ApiResponse<Map<String, Object>> resources() {
        return ApiResponse.ok(chatService.resources());
    }
}
