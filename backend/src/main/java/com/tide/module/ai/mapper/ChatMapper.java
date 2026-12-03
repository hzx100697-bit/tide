package com.tide.module.ai.mapper;

import com.tide.module.ai.entity.ChatMessage;
import com.tide.module.ai.entity.ChatSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** AI 会话与消息 Mapper。所有查询固定带 userId。 */
@Mapper
public interface ChatMapper {

    // ---------- 会话 ----------

    int insertSession(ChatSession session);

    ChatSession selectSession(@Param("userId") Long userId, @Param("id") Long id);

    /** 最近会话列表，供侧边栏 */
    List<ChatSession> selectSessions(@Param("userId") Long userId, @Param("limit") int limit);

    int touchSession(@Param("id") Long id);

    // ---------- 消息 ----------

    int insertMessage(ChatMessage msg);

    /**
     * 取最近 N 条消息作为上下文。
     *
     * <p><b>必须按时间倒序取 N 条，再在内存里翻回正序</b>。
     * 若直接按正序 LIMIT N，取到的是最早的 N 条，上下文会永远停在对话开头。
     */
    List<ChatMessage> selectRecentMessages(@Param("sessionId") Long sessionId,
                                           @Param("limit") int limit);

    long countMessages(@Param("sessionId") Long sessionId);
}
