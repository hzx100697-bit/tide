package com.tide.module.ai.insight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import com.tide.module.record.color.ColorSpace;
import com.tide.module.record.color.LabColor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 阶段性回顾：个性化建议（FR-35）、周报/月报（FR-41）、心智色彩周报（FR-36）、
 * 打卡徽章（FR-42）。
 *
 * <p>核心原则：<b>每条建议都必须挂在一个具体数字上</b>。
 * 「注意休息、保持运动」这类话对用户没有信息量，也算不上「与数据相关」。
 * 因此本类的所有文案都由指标分支生成，LLM 只负责把已算好的事实写顺，
 * 不允许它新增事实。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsightService {

    /** 里程碑（FR-42）。不做排行榜，只和自己比 */
    private static final int[] MILESTONES = {3, 7, 14, 30, 60, 100};

    private final InsightMapper mapper;
    private final AiChatService aiChatService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    // ==================================================================
    // FR-35 情绪分析与个性化建议
    // ==================================================================

    public Map<String, Object> insights(Long userId, int days) {
        int d = days == 30 ? 30 : 7;
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(d - 1L);
        Metrics m = metrics(userId, from, to);

        List<String> suggestions = new ArrayList<>();
        if (m.activeDays == 0) {
            suggestions.add("这 " + d + " 天还没有记录。先用首页的快速打卡记一次，5 秒就够。");
        } else {
            if (m.avgMood != null && m.avgMood < 4 && m.activeDays < d / 2) {
                suggestions.add("这 " + d + " 天只记了 " + m.activeDays + " 天，平均心情 "
                        + m.avgMood + "/10。先把记录频率提到隔天一次，比分析原因更有用。");
            }
            if (m.avgEfficiency != null && m.avgEfficiency < 85) {
                suggestions.add("平均睡眠效率 " + m.avgEfficiency + "%，卧床时间比实际睡着多 "
                        + m.inBedWaste + " 分钟。固定起床时间，先别提前上床。");
            }
            if (m.topDistortion != null) {
                suggestions.add("「" + m.topDistortion + "」出现了 " + m.topDistortionCount
                        + " 次。下次写下绝对化的词时，补一句例外，哪怕很小。");
            }
            if (m.streak >= 7) {
                suggestions.add("连续 " + m.streak + " 天有记录。这个频率本身就在起作用，不用加量。");
            }
            if (m.assessmentDelta != null && m.assessmentDelta > 0) {
                suggestions.add(m.lastScaleName + " 比上次高 " + m.assessmentDelta
                        + " 分。如果这个变化持续，建议找专业人士聊一次。");
            }
            if (m.avgIntensity != null && m.avgIntensity >= 70) {
                suggestions.add("情绪强度平均 " + m.avgIntensity + "/100，偏高。强度高的时候先做 4-7-8 呼吸，"
                        + "等降到 50 以下再整理想法。");
            }
        }
        if (suggestions.isEmpty()) {
            suggestions.add("这几天的记录比较平稳，没有需要特别调整的地方。保持现在的节奏即可。");
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("window", d);
        r.put("from", from.toString());
        r.put("to", to.toString());
        r.put("metrics", m.toMap());
        r.put("suggestions", suggestions.stream().limit(3).toList());
        r.put("encouragement", encouragement(m));
        r.put("source", "RULE");
        r.put("disclaimer", "建议基于你的记录统计生成，不构成诊断或治疗建议。");
        return r;
    }

    private String encouragement(Metrics m) {
        if (m.activeDays == 0) {
            return "不用一次做好，先记下一次。";
        }
        if (m.streak >= 7) {
            return "能连续记下来，说明你在认真对待自己。";
        }
        if (m.avgMood != null && m.avgMood >= 6) {
            return "这一段状态不错，值得被记下来。";
        }
        return "记录下来本身，就已经是在做事了。";
    }

    // ==================================================================
    // FR-36 / FR-41 报告
    // ==================================================================

    /** 报告周期：WEEKLY 取本周一至周日；MONTHLY 取本月；MIND_WEEKLY 取最近 7 天 */
    public Map<String, Object> report(Long userId, String type, LocalDate anchor) {
        String t = type == null ? "WEEKLY" : type.toUpperCase();
        LocalDate today = LocalDate.now();
        LocalDate base = anchor == null ? today : anchor;

        LocalDate from;
        LocalDate to;
        switch (t) {
            case "MONTHLY" -> {
                from = base.withDayOfMonth(1);
                to = base.with(TemporalAdjusters.lastDayOfMonth());
            }
            case "MIND_WEEKLY" -> {
                from = base.minusDays(6);
                to = base;
            }
            default -> {
                t = "WEEKLY";
                from = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                to = from.plusDays(6);
            }
        }
        if (to.isAfter(today)) {
            to = today;
        }

        Metrics m = metrics(userId, from, to);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", t);
        payload.put("from", from.toString());
        payload.put("to", to.toString());
        payload.put("metrics", m.toMap());
        payload.put("mainColor", m.mainColor);
        payload.put("mainColorName", m.mainColorName);
        payload.put("topEmotions", m.topEmotions);
        payload.put("highDistortions", m.distortions);
        payload.put("assessments", m.assessments);
        payload.put("comment", comment(m, t));
        payload.put("commentSource", "RULE");
        payload.put("disclaimer", "本报告由记录数据统计生成，不是医学评估。");
        return payload;
    }

    /**
     * 总评：先规则写出事实，模型可用时再润色。
     *
     * <p>模型只改「怎么说」，不改「说什么」——输入里已经给全了数字。
     * 这样即使模型胡说，用户看到的统计仍然是对的。
     */
    private String comment(Metrics m, String type) {
        String range = "WEEKLY".equals(type) ? "这周" : "这个月";
        if (m.activeDays == 0) {
            return range + "还没有记录。等你想写的时候再来，不用补。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(range).append("记了 ").append(m.activeDays).append(" 天，");
        if (m.avgMood != null) {
            sb.append("平均心情 ").append(m.avgMood).append("/10，");
        }
        if (m.volatility != null) {
            sb.append(m.volatility >= 2.0 ? "起伏比较明显" : "整体比较平稳");
        }
        if (m.mainColorName != null) {
            sb.append("，主色调是「").append(m.mainColorName).append("」");
        }
        sb.append("。");
        if (m.avgEfficiency != null) {
            sb.append("睡眠效率平均 ").append(m.avgEfficiency).append("%。");
        }
        String rule = sb.toString();

        AiChatService.Availability av = aiChatService.checkAvailability();
        if (!av.available()) {
            return rule;
        }
        try {
            AiRequest req = new AiRequest();
            req.setScene("WEEKLY");
            req.setSystemPrompt(prompt("WEEKLY",
                    "你是周报撰写助手。只根据给定数字写一段 120 字内的总评，不得新增事实、不做诊断。"));
            req.setMessages(List.of(AiRequest.Message.user(
                    "统计：" + rule + " 情绪分布：" + m.topEmotions
                            + "。请写一段 120 字内的总评。")));
            req.setMaxTokens(300);
            req.setTimeoutMs(15000L);
            AiResponse resp = aiChatService.chat(req);
            if (resp != null && resp.getContent() != null && !resp.getContent().isBlank()) {
                return resp.getContent().trim();
            }
        } catch (Exception e) {
            log.debug("周报总评调用模型失败，使用规则文案: {}", e.getMessage());
        }
        return rule;
    }

    private String prompt(String scene, String fallback) {
        try {
            Map<String, Object> row = mapper.activePrompt(scene);
            if (row != null && row.get("content") != null) {
                return row.get("content").toString();
            }
        } catch (Exception ignored) {
            // 配置表异常不该让报告失败
        }
        return fallback;
    }

    /** 保存快照：同一周期重复查看返回同一份，导出与分享才有稳定内容 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reportWithSnapshot(Long userId, String type, LocalDate anchor) {
        Map<String, Object> payload = report(userId, type, anchor);
        String t = (String) payload.get("type");
        try {
            jdbcTemplate.update("""
                    INSERT INTO report_snapshot (user_id, report_type, period_start, period_end,
                                                 payload, created_at)
                    VALUES (?, ?, ?, ?, ?, NOW(3))
                    ON DUPLICATE KEY UPDATE payload = VALUES(payload)
                    """, userId, t, LocalDate.parse((String) payload.get("from")),
                    LocalDate.parse((String) payload.get("to")),
                    objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.warn("报告快照保存失败 userId={} type={}", userId, t, e);
        }
        return payload;
    }

    /** FR-42 徽章：只与自己的连续天数比 */
    public Map<String, Object> badges(Long userId) {
        Metrics m = metrics(userId, LocalDate.now().minusDays(365), LocalDate.now());
        List<Map<String, Object>> list = new ArrayList<>();
        for (int milestone : MILESTONES) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("days", milestone);
            b.put("name", milestone + " 天");
            b.put("achieved", m.streak >= milestone || m.maxStreak >= milestone);
            b.put("current", m.streak);
            list.add(b);
        }
        int next = MILESTONES[MILESTONES.length - 1];
        for (int milestone : MILESTONES) {
            if (m.streak < milestone) {
                next = milestone;
                break;
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("streak", m.streak);
        r.put("maxStreak", m.maxStreak);
        r.put("nextMilestone", next);
        r.put("toNext", Math.max(0, next - m.streak));
        r.put("badges", list);
        r.put("notice", "不做排行榜，也不和他人比较。中断了从 1 重新开始就行。");
        return r;
    }

    // ==================================================================
    // 指标计算
    // ==================================================================

    private Metrics metrics(Long userId, LocalDate from, LocalDate to) {
        Metrics m = new Metrics();
        m.from = from;
        m.to = to;

        List<Map<String, Object>> daily = mapper.dailyMood(userId, from, to);
        m.activeDays = daily.size();
        if (!daily.isEmpty()) {
            double sum = 0;
            double sumIntensity = 0;
            List<Double> scores = new ArrayList<>();
            for (Map<String, Object> row : daily) {
                double s = num(row.get("score"));
                sum += s;
                scores.add(s);
                sumIntensity += num(row.get("intensity"));
            }
            m.avgMood = round1(sum / daily.size());
            m.avgIntensity = (int) Math.round(sumIntensity / daily.size());
            m.volatility = round1(stddev(scores, m.avgMood));
            m.bestDay = daily.stream().max(Comparator.comparingDouble(x -> num(x.get("score"))))
                    .map(x -> Map.<String, Object>of("date", x.get("d").toString(),
                            "score", round1(num(x.get("score"))))).orElse(null);
            m.worstDay = daily.stream().min(Comparator.comparingDouble(x -> num(x.get("score"))))
                    .map(x -> Map.<String, Object>of("date", x.get("d").toString(),
                            "score", round1(num(x.get("score"))))).orElse(null);
        }

        m.topEmotions = mapper.topEmotions(userId, from, to);

        Map<String, Object> sleep = mapper.sleepStats(userId, from, to);
        if (sleep != null && sleep.get("cnt") != null && num(sleep.get("cnt")) > 0) {
            m.avgEfficiency = round1(num(sleep.get("avgEff")));
            double avgDur = num(sleep.get("avgDuration"));
            m.avgSleepMin = (int) Math.round(avgDur);
            // 卧床浪费：按效率反推，不引入新字段
            if (m.avgEfficiency > 0) {
                m.inBedWaste = (int) Math.round(avgDur / m.avgEfficiency * 100 - avgDur);
            }
        }

        List<Map<String, Object>> colors = mapper.colors(userId, from, to);
        if (!colors.isEmpty()) {
            List<LabColor> labs = new ArrayList<>();
            List<Double> weights = new ArrayList<>();
            for (Map<String, Object> c : colors) {
                try {
                    labs.add(ColorSpace.hexToLab((String) c.get("hex")));
                    weights.add(1.0);
                } catch (Exception ignored) {
                    // 单条颜色解析失败不影响整体
                }
            }
            if (!labs.isEmpty()) {
                double[] w = weights.stream().mapToDouble(Double::doubleValue).toArray();
                m.mainColor = ColorSpace.labToHex(ColorSpace.mix(labs, w));
                m.mainColorName = colors.stream()
                        .filter(c -> c.get("name") != null)
                        .map(c -> (String) c.get("name"))
                        .findFirst().orElse(null);
            }
        }

        // 扭曲统计：distortion_codes 是逗号分隔的快照，必须逐条拆开数
        List<String> codes = mapper.distortionCodes(userId, from, to);
        Map<String, Long> counter = codes.stream()
                .flatMap(s -> java.util.Arrays.stream(s.split(",")))
                .map(String::trim).filter(s -> !s.isEmpty())
                .collect(Collectors.groupingBy(s -> s, Collectors.counting()));
        m.distortions = counter.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(3)
                .map(e -> Map.<String, Object>of("code", e.getKey(), "count", e.getValue()))
                .toList();
        if (!counter.isEmpty()) {
            Map.Entry<String, Long> top = counter.entrySet().stream()
                    .max(Map.Entry.comparingByValue()).orElse(null);
            if (top != null) {
                m.topDistortion = distortionName(top.getKey());
                m.topDistortionCount = top.getValue();
            }
        }

        m.thoughtCount = mapper.thoughtCount(userId, from, to);
        m.diaryCount = mapper.diaryCount(userId, from, to);
        m.usageMinutes = mapper.usageMinutes(userId, from, to);

        List<Map<String, Object>> results =
                mapper.assessmentResults(userId, from.atStartOfDay());
        m.assessments = results;
        if (results.size() >= 2) {
            Map<String, Object> latest = results.get(0);
            for (int i = 1; i < results.size(); i++) {
                if (results.get(i).get("scale_code").equals(latest.get("scale_code"))) {
                    m.assessmentDelta = (int) num(latest.get("total_score"))
                            - (int) num(results.get(i).get("total_score"));
                    m.lastScaleName = scaleName((String) latest.get("scale_code"));
                    break;
                }
            }
        } else if (results.size() == 1) {
            m.lastScaleName = scaleName((String) results.get(0).get("scale_code"));
        }

        m.streak = streakAndMax(userId).streak;
        m.maxStreak = streakAndMax(userId).max;
        return m;
    }

    private record Streak(int streak, int max) {
    }

    /** 连续天数与历史最长连续。取 400 天足够覆盖「连续一年」这类场景 */
    private Streak streakAndMax(Long userId) {
        List<LocalDate> dates = jdbcTemplate.queryForList("""
                SELECT DISTINCT d FROM (
                  SELECT record_date d FROM mood_record WHERE user_id = ? AND deleted = 0
                  UNION SELECT entry_date d FROM diary_entry WHERE user_id = ? AND deleted = 0
                  UNION SELECT DATE(created_at) d FROM thought_record WHERE user_id = ? AND deleted = 0
                  UNION SELECT checkin_date d FROM checkin_record WHERE user_id = ?
                ) t ORDER BY d DESC
                """, LocalDate.class, userId, userId, userId, userId);

        if (dates.isEmpty()) {
            return new Streak(0, 0);
        }
        LocalDate today = LocalDate.now();
        int current = 0;
        LocalDate cursor = today;
        if (!dates.contains(today)) {
            cursor = today.minusDays(1);
        }
        java.util.Set<LocalDate> set = new java.util.HashSet<>(dates);
        while (set.contains(cursor)) {
            current++;
            cursor = cursor.minusDays(1);
        }

        int max = 0;
        int run = 0;
        LocalDate prev = null;
        List<LocalDate> asc = new ArrayList<>(dates);
        java.util.Collections.sort(asc);
        for (LocalDate d : asc) {
            if (prev != null && ChronoUnit.DAYS.between(prev, d) == 1) {
                run++;
            } else {
                run = 1;
            }
            max = Math.max(max, run);
            prev = d;
        }
        return new Streak(current, max);
    }

    private static String distortionName(String code) {
        return switch (code) {
            case "allornothing" -> "全或无思维";
            case "overgeneral" -> "过度概括";
            case "filter" -> "心理过滤";
            case "discount" -> "否定正面";
            case "jump" -> "妄下结论";
            case "magnify" -> "灾难化";
            case "emotional" -> "情绪化推理";
            case "should" -> "应该式思维";
            case "label" -> "贴标签";
            case "blame" -> "个人化";
            default -> code;
        };
    }

    private static String scaleName(String code) {
        return switch (code) {
            case "PHQ9" -> "PHQ-9 抑郁自评";
            case "GAD7" -> "GAD-7 焦虑自评";
            case "PSQI" -> "PSQI 睡眠质量";
            case "MBTI" -> "MBTI 人格";
            case "RIASEC" -> "霍兰德兴趣";
            case "CAREER_ANCHOR" -> "职业锚";
            case "BIG5" -> "大五人格";
            default -> code;
        };
    }

    private static double num(Object v) {
        return v == null ? 0 : ((Number) v).doubleValue();
    }

    private static Double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static double stddev(List<Double> xs, double mean) {
        if (xs.size() < 2) {
            return 0;
        }
        double s = 0;
        for (double x : xs) {
            s += (x - mean) * (x - mean);
        }
        return Math.sqrt(s / (xs.size() - 1));
    }

    /** 指标容器。字段全部可为空——「没有数据」和「数据为 0」必须能区分 */
    static class Metrics {
        LocalDate from;
        LocalDate to;
        int activeDays;
        Double avgMood;
        Integer avgIntensity;
        Double volatility;
        Map<String, Object> bestDay;
        Map<String, Object> worstDay;
        List<Map<String, Object>> topEmotions = List.of();
        Double avgEfficiency;
        int avgSleepMin;
        int inBedWaste;
        String mainColor;
        String mainColorName;
        List<Map<String, Object>> distortions = List.of();
        String topDistortion;
        long topDistortionCount;
        int thoughtCount;
        int diaryCount;
        int usageMinutes;
        List<Map<String, Object>> assessments = List.of();
        Integer assessmentDelta;
        String lastScaleName;
        int streak;
        int maxStreak;

        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("from", from.toString());
            m.put("to", to.toString());
            m.put("activeDays", activeDays);
            m.put("avgMood", avgMood);
            m.put("avgIntensity", avgIntensity);
            m.put("volatility", volatility);
            m.put("bestDay", bestDay);
            m.put("worstDay", worstDay);
            m.put("avgEfficiency", avgEfficiency);
            m.put("avgSleepMin", avgSleepMin);
            m.put("inBedWasteMin", inBedWaste);
            m.put("mainColor", mainColor);
            m.put("mainColorName", mainColorName);
            m.put("thoughtCount", thoughtCount);
            m.put("diaryCount", diaryCount);
            m.put("usageMinutes", usageMinutes);
            m.put("streak", streak);
            m.put("assessmentDelta", assessmentDelta);
            return m;
        }
    }
}
