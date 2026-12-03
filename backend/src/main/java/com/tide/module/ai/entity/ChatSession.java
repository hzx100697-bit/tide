package com.tide.module.ai.entity;

import lombok.Data;

import java.time.LocalDateTime;

/** AI 会话，对应 chat_session 表。 */
@Data
public class ChatSession {

    private Long id;
    private Long userId;

    /** CHAT / DISTORTION / SUGGEST / WEEKLY */
    private String scene;

    private String title;
    private LocalDateTime lastMsgAt;
    private LocalDateTime createdAt;
    private Integer deleted;
}
