package com.tide.module.ai.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.ai.insight.InsightService;
import com.tide.module.ai.kb.KnowledgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/**
 * AI 辅助（FR-34/35/36）与回顾（FR-41/42）。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class InsightController {

    private final KnowledgeService knowledgeService;
    private final InsightService insightService;

    /**
     * FR-34 知识库检索问答。
     *
     * <p><b>不扣 AI 配额</b>：检索在本地完成，大多数请求不会触达模型；
     * 只有需要组织语言的少数请求才会调用。若按次扣配额，
     * 会在「本可以免费回答」的场景里消耗用户的次数，与 FR-69 的降级思路一致。
     */
    @PostMapping("/ai/knowledge/ask")
    public ApiResponse<Map<String, Object>> ask(@RequestBody Map<String, String> body) {
        String q = body.get("question");
        boolean minor = "UNDER14".equals(UserContextHolder.ageGroup())
                || "14_17".equals(UserContextHolder.ageGroup());
        return ApiResponse.ok(knowledgeService.ask(q, minor));
    }

    /** FR-35 个性化建议 */
    @GetMapping("/ai/insights")
    public ApiResponse<Map<String, Object>> insights(@RequestParam(defaultValue = "7") int days) {
        return ApiResponse.ok(insightService.insights(UserContextHolder.requireUserId(), days));
    }

    /** FR-41 周报/月报（带快照，重复查看内容稳定） */
    @GetMapping("/reports/{type}")
    public ApiResponse<Map<String, Object>> report(@PathVariable String type,
                                                   @RequestParam(required = false) String anchor) {
        LocalDate date = null;
        if (anchor != null && !anchor.isBlank()) {
            try {
                date = LocalDate.parse(anchor);
            } catch (Exception ignored) {
                // 参数不合法就按今天算，不因此报错——看报告不该被一个日期格式挡住
            }
        }
        return ApiResponse.ok(insightService.reportWithSnapshot(
                UserContextHolder.requireUserId(), type, date));
    }

    /** FR-36 心智色彩周报 */
    @GetMapping("/reports/mind-weekly")
    public ApiResponse<Map<String, Object>> mindWeekly() {
        return ApiResponse.ok(insightService.reportWithSnapshot(
                UserContextHolder.requireUserId(), "MIND_WEEKLY", LocalDate.now()));
    }

    /** FR-42 打卡与徽章 */
    @GetMapping("/badges")
    public ApiResponse<Map<String, Object>> badges() {
        return ApiResponse.ok(insightService.badges(UserContextHolder.requireUserId()));
    }

    /**
     * FR-41/49 报告导出：生成可直接打印的 HTML（前端再转长图或 PDF）。
     *
     * <p>标 {@link com.tide.web.annotation.RequireVip}：查看报告免费，导出属于增强体验。
     * 这与 FR-49 的「基础能力不付费化」一致——用户不付钱也能看到自己的数据。
     */
    @com.tide.web.annotation.RequireVip("report.export")
    @GetMapping("/reports/{type}/export")
    public org.springframework.http.ResponseEntity<byte[]> export(@PathVariable String type) {
        Map<String, Object> data = insightService.reportWithSnapshot(
                UserContextHolder.requireUserId(), type, LocalDate.now());
        String html = reportHtml(data);
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "inline; filename=\"tide-report.html\"")
                .contentType(new org.springframework.http.MediaType("text", "html",
                        java.nio.charset.StandardCharsets.UTF_8))
                .body(html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** 报告 HTML。内联样式而非外链：导出后单文件即可打开与打印 */
    private String reportHtml(Map<String, Object> d) {
        Map<?, ?> m = (Map<?, ?>) d.get("metrics");
        String color = d.get("mainColor") == null ? "#4A7E9B" : d.get("mainColor").toString();
        String[][] rows = {
                {"周期", d.get("from") + " ~ " + d.get("to")},
                {"记录天数", String.valueOf(m.get("activeDays"))},
                {"平均心情", String.valueOf(m.get("avgMood"))},
                {"情绪波动", String.valueOf(m.get("volatility"))},
                {"平均睡眠效率", String.valueOf(m.get("avgEfficiency"))},
                {"思维记录", String.valueOf(m.get("thoughtCount"))},
                {"日记", String.valueOf(m.get("diaryCount"))},
                {"主色调", (d.get("mainColorName") == null ? "—" : d.get("mainColorName"))
                        + " " + (d.get("mainColor") == null ? "" : d.get("mainColor"))},
                {"连续记录", String.valueOf(m.get("streak")) + " 天"},
        };
        StringBuilder t = new StringBuilder();
        for (String[] r : rows) {
            t.append("<tr><td class=\"k\">").append(r[0]).append("</td><td>")
                    .append(r[1] == null || "null".equals(r[1]) ? "—" : r[1])
                    .append("</td></tr>");
        }
        return """
                <!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
                <title>潮汐 · 阶段报告</title>
                <style>
                  body{font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;
                       margin:0;padding:40px;background:#F7F9FA;color:#1F2D36}
                  .card{max-width:720px;margin:0 auto;background:#fff;border-radius:16px;
                        padding:36px;box-shadow:0 8px 30px rgba(31,45,54,.08)}
                  h1{font-size:22px;margin:0 0 4px} .sub{color:#6B7B85;font-size:13px;margin-bottom:24px}
                  .dot{display:inline-block;width:12px;height:12px;border-radius:50%%;background:%s;
                       margin-right:6px;vertical-align:middle}
                  table{width:100%%;border-collapse:collapse;font-size:14px}
                  td{padding:10px 0;border-bottom:1px solid #E3E9EC}
                  td.k{color:#6B7B85;width:40%%}
                  .comment{margin-top:24px;padding:16px;background:#F7F9FA;border-radius:12px;
                           font-size:14px;line-height:1.8}
                  .foot{margin-top:24px;color:#6B7B85;font-size:12px}
                </style></head><body><div class="card">
                <h1><span class="dot"></span>潮汐 · 阶段报告</h1>
                <div class="sub">%s 至 %s</div>
                <table>%s</table>
                <div class="comment">%s</div>
                <div class="foot">本报告由记录数据统计生成，不是医学评估，也不构成诊断或治疗建议。</div>
                </div></body></html>
                """.formatted(color, d.get("from"), d.get("to"), t, d.get("comment"));
    }
}
