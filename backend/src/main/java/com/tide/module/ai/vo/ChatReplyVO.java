package com.tide.module.ai.vo;

import com.tide.gateway.quota.QuotaService;
import lombok.Data;

import java.util.Map;

/**
 * 一次对话的完整出参。
 *
 * <p>{@code crisisLevel} 由前端决定是否置顶求助横幅；
 * {@code resources} 只在命中危机时非空——不在平时下发，
 * 避免用户把求助热线当成页面装饰而忽略。
 */
@Data
public class ChatReplyVO {

    private Long sessionId;
    private String reply;

    /** 剩余配额快照，前端据此更新顶部提示条，无需二次请求 */
    private QuotaService.QuotaSnapshot quota;

    /** 0 无风险 / 1 明确高危 / 2 疑似风险 */
    private int crisisLevel;

    /** 命中危机时的求助资源；未命中为 null */
    private Map<String, Object> resources;

    /** 本次回复的模式提示：NORMAL / CRISIS_SHORT_CIRCUIT */
    private String mode;

    public static ChatReplyVO normal(Long sessionId, String reply, QuotaService.QuotaSnapshot quota) {
        ChatReplyVO v = new ChatReplyVO();
        v.sessionId = sessionId;
        v.reply = reply;
        v.quota = quota;
        v.crisisLevel = 0;
        v.mode = "NORMAL";
        return v;
    }

    public static ChatReplyVO crisis(Long sessionId, int level, String reply,
                                     Map<String, Object> resources,
                                     QuotaService.QuotaSnapshot quota) {
        ChatReplyVO v = new ChatReplyVO();
        v.sessionId = sessionId;
        v.reply = reply;
        v.quota = quota;
        v.crisisLevel = level;
        v.resources = resources;
        v.mode = "CRISIS_SHORT_CIRCUIT";
        return v;
    }
}
