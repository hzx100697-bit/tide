package com.tide.module.exercise.thought.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import com.tide.gateway.quota.QuotaService;
import com.tide.module.exercise.thought.entity.DistortionTag;
import com.tide.module.exercise.thought.entity.ThoughtEmotion;
import com.tide.module.exercise.thought.entity.ThoughtRecord;
import com.tide.module.exercise.thought.mapper.DistortionTagMapper;
import com.tide.module.exercise.thought.mapper.ThoughtRecordMapper;
import com.tide.module.membership.service.VipQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * AI 认知扭曲识别（FR-20）。
 *
 * <p><b>执行顺序，以及为什么是这个顺序</b>：
 * <pre>
 *   1 本地规则先跑一遍      ── 永远成功，零成本，先给一个可用的结果
 *   2 模型可用？可用才调    ── 不可用直接返回规则结果，不报错
 *   3 模型结果解析失败       ── 回落规则结果，不报错
 *   4 合并去重
 * </pre>
 *
 * <p>为什么规则在前、模型在后：这一步的失败代价不对称。模型挂了如果直接报错，
 * 用户当场做不完这份记录；而先有规则结果、模型再补充，最坏情况只是结果粗略一点。
 * 需求书 FR-19 异常栏写的正是「AI 分析失败降级为手动勾选」——
 * 降级不是「报个错让用户自己勾」，而是「照样给候选，用户可以改」。
 *
 * <p><b>配额只在使用模型时扣一次</b>。规则命中不扣——本地计算不产生成本。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DistortionDetectService {

    private final AiChatService aiChatService;
    private final QuotaService quotaService;
    private final VipQueryService vipQueryService;
    private final DistortionTagMapper distortionTagMapper;
    private final ThoughtRecordMapper thoughtRecordMapper;
    private final LocalDistortionRules localRules;
    private final ObjectMapper objectMapper;

    @Value("${tide.distortion.timeout-ms:15000}")
    private long timeoutMs;

    @Value("${tide.distortion.max-tokens:700}")
    private int maxTokens;

    /** 反馈文案上限。需求书 FR-20 写的是「温和反馈 ≤400 字」 */
    private static final int FEEDBACK_MAX = 400;

    /**
     * 提示词。
     *
     * <p>几个约束都不是可选的：
     * <ul>
     *   <li><b>只能从给定编码里选</b>。不限定的话模型会自创「过度自责」这类名字，
     *       前端拿不到对应中文名，只能显示个空标签；</li>
     *   <li><b>强制 JSON</b>。这是要落库的结构化数据，不是给人读的段落；</li>
     *   <li><b>「判断不出就返回空数组」</b>。不写这句，模型倾向于凑满，
     *       而凑出来的错误标签会让用户怀疑整个功能；</li>
     *   <li><b>反馈要温和、不评判</b>。用户写的是自己最难受时刻的想法，
     *       任何「你这样想是不对的」都会让人立刻关掉页面。</li>
     * </ul>
     */
    private static final String SYSTEM_PROMPT = """
            你是「潮汐」应用里帮助用户识别认知扭曲的助手。认知扭曲是 CBT 里的概念，
            指人在情绪低落时容易出现的、不太准确但很自然的思维习惯。

            你的任务：读用户的情境、自动思维和情绪，判断这句话可能属于下列哪几种扭曲。

            可选编码（只能从这里选，不得自创）：
            %s

            要求：
            1 扭曲候选最多 4 个，按可能性从高到低。判断不出就返回空数组，不要凑数。
            2 每个候选用一句话说明「这句话里的哪个部分体现了它」，30 字以内。
            3 feedback 是一段温和的反馈，200 字以内，要求：
              - 先承认这种想法在当时的处境里是自然的，不评判、不说「你想错了」
              - 再指出可以松动的地方
              - 不做诊断，不用「抑郁」「焦虑症」「患者」这类词
            4 alternative 给一句替代表述，用「更站得住的说法」的角度，不是「往好处想」。
            5 evidenceDirections 给 2~3 条「可以去找哪些反对证据」的方向，每条 40 字以内。
            6 只输出 JSON，不要解释性文字，不要 markdown 代码块。

            输出格式：
            {"items":[{"code":"allornothing","reason":"把结果分成完全成功或彻底失败"}],
             "feedback":"…","alternative":"…","evidenceDirections":["…","…"]}
            """;

    /**
     * 分析一条已保存的思维记录。
     *
     * <p>为什么挂在「已保存的记录」上而不是独立接口：
     * 需求书要求分步填写且每步可暂存，用户在走到第 6 栏时记录已经在库里了。
     * 挂在记录上还顺带解决了归属校验——分析别人的记录必须失败。
     */
    public AnalysisResult analyze(Long userId, Long recordId, boolean vip) {
        ThoughtRecord record = thoughtRecordMapper.selectByUserAndId(userId, recordId);
        if (record == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "记录不存在或已删除");
        }

        List<DistortionTag> tags = distortionTagMapper.selectAll();
        String input = composeInput(record, tags);

        // ---- 1. 规则先跑：永远成功，给一个保底结果 ----
        List<LocalDistortionRules.Hit> ruleHits = localRules.detect(
                (nullToEmpty(record.getAutoThought()) + " " + nullToEmpty(record.getSituation())).trim(),
                tags);

        // ---- 2. 模型可用性 ----
        AiChatService.Availability availability = aiChatService.checkAvailability();
        if (!availability.available()) {
            log.info("扭曲识别走规则降级：{}", availability.reason());
            return degraded(ruleHits, "AI 暂时不可用，下面是按常见说法给的候选，你可以自己改");
        }

        // ---- 3. 扣配额 + 调模型 ----
        quotaService.tryConsume(userId, vip);

        AiRequest req = new AiRequest();
        req.setScene("DISTORTION");
        req.setSystemPrompt(SYSTEM_PROMPT.formatted(describeCodes(tags)));
        req.getMessages().add(AiRequest.Message.user(input));
        req.setMaxTokens(maxTokens);
        req.setTimeoutMs(timeoutMs);

        AiResponse resp;
        try {
            resp = aiChatService.chat(req);
        } catch (BizException e) {
            // 超时/熔断：配额退还，回落规则结果。用户不该因为模型慢就做不了记录
            quotaService.refund(userId, vip);
            log.warn("扭曲识别 AI 调用失败，回落规则结果 userId={} err={}", userId, e.getMessage());
            return degraded(ruleHits, "AI 这次没连上，下面是按常见说法给的候选");
        } catch (Exception e) {
            quotaService.refund(userId, vip);
            log.error("扭曲识别 AI 调用异常 userId={}", userId, e);
            return degraded(ruleHits, "AI 这次没连上，下面是按常见说法给的候选");
        }

        // ---- 4. 解析：失败也回落，不抛异常 ----
        AnalysisResult parsed = parse(resp.getContent(), tags);
        if (parsed == null) {
            log.info("扭曲识别结果解析失败，回落规则 userId={}", userId);
            return degraded(ruleHits, "AI 的回复没法解析，下面是按常见说法给的候选");
        }

        // ---- 5. 合并：AI 在前，规则补漏 ----
        List<Item> merged = merge(parsed.items(), toItems(ruleHits));
        return new AnalysisResult(merged, parsed.feedback(), parsed.alternative(),
                parsed.evidenceDirections(), "AI", null);
    }

    // ------------------------------------------------------------------
    // 组装与分析
    // ------------------------------------------------------------------

    /** 把情境、自动思维、情绪拼成一段给模型看的输入 */
    private String composeInput(ThoughtRecord r, List<DistortionTag> tags) {
        StringBuilder sb = new StringBuilder();
        if (notBlank(r.getSituation())) {
            sb.append("情境：").append(r.getSituation()).append('\n');
        }
        if (notBlank(r.getAutoThought())) {
            sb.append("自动思维：").append(r.getAutoThought()).append('\n');
        }

        // 情绪条目：按记录里的情绪名取强度。这里只给名字和强度，
        // 不给 emotion_item 的主键——模型不需要，传过去只是噪音
        List<ThoughtEmotion> emotions = thoughtRecordMapper
                .selectEmotionsByRecordIds(List.of(r.getId()));
        if (!emotions.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (ThoughtEmotion e : emotions) {
                String s = e.getEmotionName();
                if (e.getIntensity() != null) {
                    s += "（强度 " + e.getIntensity() + "/100）";
                }
                parts.add(s);
            }
            sb.append("情绪：").append(String.join("、", parts)).append('\n');
        }
        return sb.toString().trim();
    }

    /**
     * 解析模型输出。
     *
     * <p>要容忍三种「不该出现但一定会出现」的情况：
     * 包了 markdown 代码块、前后多了一句说明、返回了不存在的编码（幻觉）。
     * 第三种必须过滤，否则前端翻译不出中文名。
     */
    private AnalysisResult parse(String raw, List<DistortionTag> tags) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String json = extractJson(raw);
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(json);

            List<Item> items = new ArrayList<>();
            JsonNode arr = root.get("items");
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    String code = n.path("code").asText(null);
                    if (code == null || code.isBlank()) {
                        continue;
                    }
                    DistortionTag tag = findTag(tags, code.trim());
                    if (tag == null) {
                        log.debug("模型返回了未知编码 {}，已忽略", code);
                        continue;
                    }
                    String reason = n.path("reason").asText("").trim();
                    items.add(new Item(tag.getCode(), tag.getName(),
                            reason.isEmpty() ? tag.getDefinition() : reason, "AI"));
                }
            }
            // 需求书：最多 4 个
            if (items.size() > 4) {
                items = items.subList(0, 4);
            }

            String feedback = truncate(root.path("feedback").asText(""), FEEDBACK_MAX);
            String alternative = root.path("alternative").asText("").trim();

            List<String> directions = new ArrayList<>();
            JsonNode d = root.get("evidenceDirections");
            if (d != null && d.isArray()) {
                for (JsonNode n : d) {
                    String s = n.asText("").trim();
                    if (!s.isEmpty()) {
                        directions.add(s);
                    }
                }
            }

            // feedback 为空说明返回的根本不是这个结构，当作解析失败，
            // 让它走规则兜底——比返回一个空壳结果诚实
            if (feedback.isEmpty()) {
                return null;
            }
            return new AnalysisResult(items, feedback,
                    alternative.isEmpty() ? null : alternative, directions, "AI", null);
        } catch (Exception e) {
            log.warn("扭曲识别结果解析失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 找第一个 { 与最后一个 } 之间的内容，而不是用正则匹配整个 JSON——
     * 正则处理嵌套花括号会失败，而模型偶尔会返回带嵌套字段的结果。
     */
    private String extractJson(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return raw.substring(start, end + 1);
    }

    private String describeCodes(List<DistortionTag> tags) {
        StringBuilder sb = new StringBuilder();
        for (DistortionTag t : tags) {
            sb.append("- ").append(t.getCode()).append("：").append(t.getName())
                    .append("（").append(t.getDefinition()).append("）\n");
        }
        return sb.toString();
    }

    /**
     * 降级结果。
     *
     * <p>文案要如实说明是本地规则给的，不假装是模型判断——
     * 用户知道这条判断是怎么来的，才知道该信几分。
     * 反对证据方向给一份通用的，因为这一步本来就需要人自己想。
     *
     * <p><b>替代表述也给一句，只是换成模板写法</b>：FR-20 要求输出里含
     * 「更平衡的说法」。模型不可用时这一栏留空，用户会觉得功能缺了一块；
     * 而模板能给的只是句式引导（把断言换成「这次 + 我暂时不知道」），
     * 不揣测具体内容——对方为什么没回，系统无从得知，编出来就是不诚实。
     */
    private AnalysisResult degraded(List<LocalDistortionRules.Hit> hits, String notice) {
        return new AnalysisResult(
                toItems(hits),
                "这一刻没连上模型，下面这几条是按常见说法给的候选，不一定准，你自己判断要不要勾。",
                "可以试着把这句话改成「这次……，我暂时还不知道原因」的句式。"
                        + "不是要你往好处想，只是把一个断定，换成一个还有余地的说法。",
                List.of("有没有哪怕一次不是这样的？",
                        "如果把「总是」「从不」换成「这次」，这句话还成立吗？"),
                "RULE",
                notice);
    }

    /**
     * 合并两路结果。
     *
     * <p>顺序上 AI 在前，因为模型能看语境，通常更准；
     * 规则补在后面，用于兜住模型漏掉的明显语言标记。
     * 同一编码只保留一条——同一个标签出现两次，用户会以为系统出错了。
     */
    private List<Item> merge(List<Item> primary, List<Item> fallback) {
        List<Item> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Item item : primary) {
            if (seen.add(item.code())) {
                result.add(item);
            }
        }
        for (Item item : fallback) {
            if (seen.add(item.code())) {
                result.add(item);
            }
        }
        return result.size() > 4 ? result.subList(0, 4) : result;
    }

    private List<Item> toItems(List<LocalDistortionRules.Hit> hits) {
        List<Item> list = new ArrayList<>();
        for (LocalDistortionRules.Hit h : hits) {
            String reason = h.matchedWords().isEmpty()
                    ? "这句话里出现了这类表达"
                    : "这句话里的「" + String.join("」「", h.matchedWords()) + "」是这类思维习惯的常见说法";
            list.add(new Item(h.code(), h.name(), reason, "RULE"));
        }
        return list;
    }

    private DistortionTag findTag(List<DistortionTag> tags, String code) {
        for (DistortionTag t : tags) {
            if (t.getCode().equals(code)) {
                return t;
            }
        }
        return null;
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * 一条扭曲候选。
     *
     * @param source AI 或 RULE。前端要显示出来，让用户知道这条判断是怎么来的
     */
    public record Item(String code, String name, String reason, String source) {
    }

    /**
     * 分析结果（FR-20 输出）。
     *
     * @param items              扭曲候选，≤4
     * @param feedback           温和反馈，≤400 字
     * @param alternative        替代表述建议，可能为 null（降级时没有）
     * @param evidenceDirections 反对证据的思考方向
     * @param source             AI / RULE
     * @param notice             降级说明，正常时为 null
     */
    public record AnalysisResult(List<Item> items, String feedback, String alternative,
                                 List<String> evidenceDirections, String source, String notice) {
    }
}
