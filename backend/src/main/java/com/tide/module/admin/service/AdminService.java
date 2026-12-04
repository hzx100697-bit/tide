package com.tide.module.admin.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.admin.mapper.AdminMapper;
import com.tide.module.ai.kb.KnowledgeService;
import com.tide.module.minor.service.MinorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统管理：知识库维护（FR-46）、提示词与参数（FR-47）、安全审计（FR-48）。
 *
 * <p>审计导出<b>只导出脱敏后的元数据</b>：事件等级、动作、时间、处理人。
 * 原始内容（用户写了什么）不入审计，也不出现在导出文件里——
 * 审计的目的是追溯「系统做了什么」，不是留一份用户日记的副本。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    private final AdminMapper mapper;
    private final KnowledgeService knowledgeService;
    private final MinorService minorService;

    // ==================================================================
    // FR-47 提示词
    // ==================================================================

    public List<Map<String, Object>> prompts(String scene) {
        return mapper.prompts(scene == null || scene.isBlank() ? "CHAT" : scene);
    }

    /**
     * 新增提示词版本。
     *
     * <p>不直接启用：新版本先落库为停用状态，由管理员确认后再启用。
     * 这样「写错提示词」不会立刻影响线上对话。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createPrompt(Long adminId, Map<String, Object> body, String ip) {
        String scene = str(body.get("scene"), "CHAT").toUpperCase();
        String content = str(body.get("content"), "");
        if (content.length() < 20) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "提示词至少 20 字，过短容易失去约束");
        }
        double temp = body.get("temperature") == null ? 0.6
                : ((Number) body.get("temperature")).doubleValue();
        if (temp < 0 || temp > 1.2) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "温度应在 0~1.2 之间");
        }
        int maxTokens = body.get("maxTokens") == null ? 800
                : ((Number) body.get("maxTokens")).intValue();
        if (maxTokens < 100 || maxTokens > 4000) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "maxTokens 应在 100~4000 之间");
        }
        int version = mapper.maxVersion(scene) + 1;
        mapper.insertPrompt(scene, version, content,
                java.math.BigDecimal.valueOf(temp), maxTokens, str(body.get("remark"), null));
        mapper.log(adminId, "PROMPT_CREATE", "prompt", scene + " v" + version,
                "新增版本，未启用", ip);
        return Map.of("scene", scene, "version", version, "enabled", false,
                "note", "新版本默认停用，确认后点击启用");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> enablePrompt(Long adminId, Long id, String scene, String ip) {
        mapper.disableScene(scene);
        if (mapper.enablePrompt(id) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "提示词版本不存在");
        }
        mapper.log(adminId, "PROMPT_ENABLE", "prompt", String.valueOf(id), scene, ip);
        return Map.of("enabled", true, "id", id, "scene", scene);
    }

    // ==================================================================
    // FR-46 知识库
    // ==================================================================

    public List<Map<String, Object>> bases() {
        return knowledgeService.bases();
    }

    public Long createBase(Long adminId, String title, String category, String ip) {
        if (title == null || title.isBlank()) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写知识条目标题");
        }
        Long id = knowledgeService.createBase(title, category);
        mapper.log(adminId, "KB_CREATE", "knowledge_base", String.valueOf(id), title, ip);
        return id;
    }

    public void updateBase(Long adminId, Long id, String title, String category,
                           boolean enabled, String ip) {
        knowledgeService.updateBase(id, title, category, enabled);
        // 变更后需重建索引：本项目检索是实时的，重建等价于清空缓存（无缓存即无需操作）
        mapper.log(adminId, "KB_UPDATE", "knowledge_base", String.valueOf(id),
                "enabled=" + enabled, ip);
    }

    public void deleteBase(Long adminId, Long id, String ip) {
        knowledgeService.deleteBase(id);
        mapper.log(adminId, "KB_DELETE", "knowledge_base", String.valueOf(id), null, ip);
    }

    public List<Map<String, Object>> chunks(Long baseId) {
        return knowledgeService.chunks(baseId);
    }

    public void addChunk(Long adminId, Long baseId, String content, String ip) {
        if (content == null || content.length() < 20) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "切片内容至少 20 字");
        }
        if (content.length() > 2000) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "单段切片不超过 2000 字，请拆分");
        }
        knowledgeService.addChunk(baseId, content);
        mapper.log(adminId, "KB_CHUNK_ADD", "knowledge_base", String.valueOf(baseId), null, ip);
    }

    public void deleteChunk(Long adminId, Long id, Long baseId, String ip) {
        knowledgeService.deleteChunk(id, baseId);
        mapper.log(adminId, "KB_CHUNK_DELETE", "knowledge_base", String.valueOf(baseId), null, ip);
    }

    // ==================================================================
    // FR-48 审计
    // ==================================================================

    public Map<String, Object> audit(Integer level, String action,
                                     LocalDateTime from, LocalDateTime to) {
        LocalDateTime end = to == null ? LocalDateTime.now() : to;
        LocalDateTime start = from == null ? end.minusDays(7) : from;
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("from", start);
        r.put("to", end);
        r.put("safetyEvents", mapper.safetyEvents(level, start, end));
        r.put("aiAudits", mapper.aiAudits(start, end));
        r.put("adminLogs", mapper.adminLogs(action, start, end));
        r.put("masking", "内容已脱敏：仅保留等级、动作、时间与命中关键词，不展示用户原文");
        r.put("summary", Map.of(
                "users", mapper.userCount(),
                "moodRecords", mapper.moodCount(),
                "openSafetyEvents", mapper.openSafetyEvents()));
        return r;
    }

    /** 导出 CSV：三类合并成一张表，字段统一为 时间/类型/等级/动作/摘要 */
    public String exportCsv(Integer level, LocalDateTime from, LocalDateTime to) {
        Map<String, Object> data = audit(level, null, from, to);
        StringBuilder sb = new StringBuilder("\uFEFF时间,类型,等级,动作,摘要\n");
        for (Map<String, Object> e : (List<Map<String, Object>>) data.get("safetyEvents")) {
            sb.append(csvRow(e.get("created_at"), "安全事件", e.get("level"),
                    "DETECTED", "命中关键词：" + safe(e.get("keyword")))).append('\n');
        }
        for (Map<String, Object> e : (List<Map<String, Object>>) data.get("aiAudits")) {
            sb.append(csvRow(e.get("created_at"), "AI 调用", e.get("risk_level"),
                    e.get("result_code"), "场景 " + safe(e.get("scene"))
                            + "，耗时 " + safe(e.get("elapsed_ms")) + "ms")).append('\n');
        }
        for (Map<String, Object> e : (List<Map<String, Object>>) data.get("adminLogs")) {
            sb.append(csvRow(e.get("created_at"), "后台操作", "-",
                    e.get("action"), safe(e.get("detail")))).append('\n');
        }
        return sb.toString();
    }

    private static String csvRow(Object time, String type, Object level, Object action, String detail) {
        return String.join(",",
                q(time), q(type), q(level), q(action), q(detail));
    }

    private static String q(Object v) {
        String s = v == null ? "" : v.toString().replace("\"", "\"\"")
                .replace("\n", " ").replace("\r", " ");
        return "\"" + s + "\"";
    }

    private static String safe(Object v) {
        return v == null ? "" : v.toString();
    }

    // ==================================================================
    // 审核队列（FR-55 申诉、FR-68 学生认证）
    // ==================================================================

    public Map<String, Object> reviewQueue() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("appeals", minorService.pendingAppeals());
        r.put("students", mapper.pendingStudents());
        return r;
    }

    public Map<String, Object> reviewAppeal(Long adminId, Long id, boolean approve,
                                            String note, String ip) {
        Map<String, Object> r = minorService.reviewAppeal(adminId, id, approve, note);
        mapper.log(adminId, approve ? "APPEAL_APPROVE" : "APPEAL_REJECT",
                "appeal_record", String.valueOf(id), note, ip);
        return r;
    }

    public Map<String, Object> reviewStudent(Long adminId, Long id, boolean approve,
                                             String reason, String ip) {
        int n = mapper.reviewStudent(id, approve ? "APPROVED" : "REJECTED", reason);
        if (n == 0) {
            throw BizException.of(ErrorCode.CONFLICT, "该申请已处理");
        }
        mapper.log(adminId, approve ? "STUDENT_APPROVE" : "STUDENT_REJECT",
                "student_verification", String.valueOf(id), reason, ip);
        return Map.of("state", approve ? "APPROVED" : "REJECTED",
                "note", approve ? "人工证明材料已在通过时清除，仅保留院校、层次与毕业年份" : null);
    }

    private static String str(Object v, String def) {
        return v == null || v.toString().isBlank() ? def : v.toString();
    }
}
