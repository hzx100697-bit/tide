package com.tide.module.ai.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 消息明细，对应 chat_message 表。
 *
 * <p><b>content 不写进日志</b>。这是产品承诺的一部分：
 * 用户在对话里说的内容属于最敏感的数据，日志系统通常保留更久、
 * 访问权限更宽，一旦落日志等于把保护等级降级。
 */
@Data
public class ChatMessage {

    private Long id;
    private Long sessionId;
    private Long userId;

    /** user / assistant */
    private String role;

    private String content;
    private Integer inputTokens;
    private Integer outputTokens;
    private String model;

    /** 命中安全规则标记，供事后审计 */
    private Integer flagged;

    private LocalDateTime createdAt;
    private Integer deleted;
}
