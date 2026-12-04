package com.tide.module.notify;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 站内消息（FR-58）。
 *
 * <p>只有「读」与「标记已读」两类操作，生成由定时任务负责。
 * 不做删除：提醒类消息留着能回看，删掉反而让用户怀疑「是不是漏了什么」。
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotifyController {

    private final JdbcTemplate jdbc;

    @GetMapping
    public ApiResponse<Map<String, Object>> list() {
        Long userId = UserContextHolder.requireUserId();
        List<Map<String, Object>> items = jdbc.queryForList("""
                SELECT id, type, title, content, read_at, created_at
                FROM notification WHERE user_id = ?
                ORDER BY created_at DESC LIMIT 50
                """, userId);
        Integer unread = jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification WHERE user_id = ? AND read_at IS NULL
                """, Integer.class, userId);
        return ApiResponse.ok(Map.of("items", items, "unread", unread == null ? 0 : unread));
    }

    @PostMapping("/{id}/read")
    public ApiResponse<Void> read(@PathVariable Long id) {
        jdbc.update("""
                UPDATE notification SET read_at = NOW(3)
                WHERE id = ? AND user_id = ? AND read_at IS NULL
                """, id, UserContextHolder.requireUserId());
        return ApiResponse.ok();
    }

    @PostMapping("/read-all")
    public ApiResponse<Void> readAll() {
        jdbc.update("""
                UPDATE notification SET read_at = NOW(3)
                WHERE user_id = ? AND read_at IS NULL
                """, UserContextHolder.requireUserId());
        return ApiResponse.ok();
    }
}
