package com.tide.module.ai.kb;

import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识库检索问答（FR-34）。
 *
 * <p><b>检索不用向量也能用</b>：知识库规模在几百段以内时，
 * 中文 2-gram 覆盖率 + IDF 加权的效果和向量检索差距不大，而且完全离线、
 * 不产生额外费用、结果可解释（能说清为什么命中这一段）。
 * 表里保留了 {@code embedding} 列，规模上来后可平滑切换，不改接口。
 *
 * <p><b>低于阈值必须拒答</b>：硬答会编。宁可说「知识库中没有找到确切依据」，
 * 并给一个可行的下一步（换个说法 / 问 AI / 看自助索引）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    /** 低于该分数视为「没有相关依据」。0.12 是 30 段语料上试出来的：再低会命中无关段 */
    private static final double MIN_SCORE = 0.12;
    private static final int TOP_K = 3;
    /** 单段注入上限，防止把整篇塞进上下文 */
    private static final int SNIPPET_MAX = 220;

    private final KnowledgeMapper km;
    private final AiChatService aiChatService;

    public Map<String, Object> ask(String question, boolean minor) {
        if (question == null || question.trim().length() < 2) {
            return Map.of("answer", "请把问题说得再具体一点，比如「睡不着怎么办」。",
                    "sources", List.of(), "matched", false);
        }
        List<Chunk> all = km.allChunks();
        List<Scored> scored = rank(question, all);

        Map<String, Object> r = new LinkedHashMap<>();
        if (scored.isEmpty() || scored.get(0).score < MIN_SCORE) {
            r.put("matched", false);
            r.put("sources", List.of());
            r.put("answer", "知识库里没有找到确切的依据，我不想凭空给你一个说法。\n\n"
                    + "可以试试：①换个说法再问一次；②在「自助索引」里按情绪或困扰找对应练习；"
                    + "③如果你愿意，可以直接和 AI 助手聊，它能看到你的上下文。");
            r.put("suggestion", "换一种问法，或使用自助索引");
            return r;
        }

        List<Scored> top = scored.subList(0, Math.min(TOP_K, scored.size()));
        String answer = generate(question, top, minor);
        List<Map<String, Object>> sources = new ArrayList<>();
        int i = 1;
        for (Scored s : top) {
            sources.add(Map.of("index", i++, "title", s.chunk.getTitle(), "chunkNo", s.chunk.getChunkNo(),
                    "snippet", clip(s.chunk.getContent()), "score", Math.round(s.score * 100) / 100.0));
        }
        r.put("matched", true);
        r.put("answer", answer);
        r.put("sources", sources);
        r.put("degraded", answer.startsWith("[本地检索]"));
        r.put("disclaimer", "以上内容来自内置知识库，不构成诊断或治疗建议。");
        return r;
    }

    /**
     * 有模型时生成，无模型时退回「引用原文」。
     *
     * <p>降级不是失败：用户拿到的仍是知识库里的原句，只是少了组织语言这一步。
     * 这也是 FR-34 的验收要求——越界拒答、有据可查，两者都不依赖模型。
     */
    private String generate(String question, List<Scored> top, boolean minor) {
        StringBuilder ctx = new StringBuilder();
        int i = 1;
        for (Scored s : top) {
            ctx.append("[").append(i++).append("] ").append(s.chunk.getTitle()).append("：")
                    .append(s.chunk.getContent()).append("\n");
        }

        AiChatService.Availability av = aiChatService.checkAvailability();
        if (av.available()) {
            try {
                AiRequest req = new AiRequest();
                req.setScene("KB");
                req.setSystemPrompt(minor
                        ? "你是知识库问答助手。只能依据提供的资料回答，用 [1][2] 标注来源。"
                        + "不诊断、不提供药物与剂量、不讨论自伤方法。语气平和，120 字内。"
                        : "你是知识库问答助手。只能依据提供的资料回答，用 [1][2] 标注来源。"
                        + "资料没有覆盖的部分明确说「资料中没有提到」。不诊断、不提供药物建议。150 字内。");
                req.setMessages(List.of(AiRequest.Message.user(
                        "资料：\n" + ctx + "\n问题：" + question)));
                req.setMaxTokens(400);
                req.setTimeoutMs(15000L);
                AiResponse resp = aiChatService.chat(req);
                if (resp != null && resp.getContent() != null && !resp.getContent().isBlank()) {
                    return resp.getContent().trim();
                }
            } catch (Exception e) {
                log.debug("知识库问答调用模型失败，降级为原文引用: {}", e.getMessage());
            }
        }

        StringBuilder sb = new StringBuilder("[本地检索] 根据知识库，相关内容如下：\n\n");
        int idx = 1;
        for (Scored s : top) {
            sb.append(idx++).append(". ").append(s.chunk.getTitle()).append("：")
                    .append(clip(s.chunk.getContent())).append("\n\n");
        }
        sb.append("（当前未接入模型，以上为知识库原文摘录，未做改写。）");
        return sb.toString();
    }

    // ==================================================================
    // 检索
    // ==================================================================

    /**
     * 检索单元。用普通类而不是 record：MyBatis 把结果集映射到 record
     * 需要「构造参数名与列名严格对应 + 编译保留参数名」，换个构建工具就可能失败。
     * 一个带 setter 的类没有这个不确定性。
     */
    @lombok.Data
    public static class Chunk {
        private Long id;
        private Long baseId;
        private String title;
        private Integer chunkNo;
        private String content;
    }

    record Scored(Chunk chunk, double score) {
    }

    /**
     * 打分：查询词在段落中的覆盖率 × IDF，标题命中额外加权。
     *
     * <p>为什么用覆盖率而不是词频：用户问「睡不着怎么办」，
     * 一段里出现十次「睡」但没提「怎么办」，不如一段同时覆盖三个词有用。
     * 覆盖率天然惩罚「只重复一个词」的段落。
     */
    List<Scored> rank(String question, List<Chunk> all) {
        Set<String> q = tokens(question);
        if (q.isEmpty()) {
            return List.of();
        }
        int n = Math.max(1, all.size());
        Map<String, Integer> df = new HashMap<>();
        List<Set<String>> docTokens = new ArrayList<>();
        for (Chunk c : all) {
            Set<String> t = tokens(c.content + " " + c.title);
            docTokens.add(t);
            for (String term : q) {
                if (t.contains(term)) {
                    df.merge(term, 1, Integer::sum);
                }
            }
        }
        List<Scored> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Set<String> t = docTokens.get(i);
            double sum = 0;
            double weightSum = 0;
            for (String term : q) {
                double idf = Math.log(1 + (double) n / (1 + df.getOrDefault(term, 0)));
                // 单字权重低：中文单字区分度差，「的」「我」几乎无信息
                double w = term.length() == 1 ? 0.3 : 1.0;
                weightSum += w;
                if (t.contains(term)) {
                    sum += idf * w;
                }
            }
            double score = weightSum == 0 ? 0 : sum / (weightSum * Math.log(2 + n / 2.0));
            if (t.contains(question.trim())) {
                score += 0.15;
            }
            out.add(new Scored(all.get(i), score));
        }
        out.sort(Comparator.comparingDouble(Scored::score).reversed());
        return out;
    }

    /** 中文取 2-gram；英文与数字按词。去重后作为检索词集合 */
    static Set<String> tokens(String text) {
        Set<String> set = new HashSet<>();
        if (text == null) {
            return set;
        }
        String cleaned = text.replaceAll("[\\p{Punct}\\s]+", " ").toLowerCase();
        for (String seg : cleaned.split("\\s+")) {
            if (seg.isEmpty()) {
                continue;
            }
            if (seg.matches("[a-z0-9]+")) {
                if (seg.length() >= 2) {
                    set.add(seg);
                }
                continue;
            }
            for (int i = 0; i < seg.length(); i++) {
                if (i + 1 < seg.length()) {
                    set.add(seg.substring(i, i + 2));
                }
                set.add(String.valueOf(seg.charAt(i)));
            }
        }
        return set;
    }

    private static String clip(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= SNIPPET_MAX ? s : s.substring(0, SNIPPET_MAX) + "…";
    }

    // ==================================================================
    // FR-46 管理端维护
    // ==================================================================

    public List<Map<String, Object>> bases() {
        return km.listBases();
    }

    public Long createBase(String title, String category) {
        km.insertBase(title, category);
        return km.lastInsertId();
    }

    public void updateBase(Long id, String title, String category, boolean enabled) {
        km.updateBase(id, title, category, enabled ? 1 : 0);
    }

    public void deleteBase(Long id) {
        km.softDeleteBase(id);
    }

    public List<Map<String, Object>> chunks(Long baseId) {
        return km.listChunks(baseId);
    }

    /** 新增切片后重算 chunk_count，保证列表页的数量与实际一致 */
    public void addChunk(Long baseId, String content) {
        int no = km.maxChunkNo(baseId) + 1;
        km.insertChunk(baseId, no, content);
        km.refreshChunkCount(baseId);
    }

    public void deleteChunk(Long id, Long baseId) {
        km.deleteChunk(id);
        km.refreshChunkCount(baseId);
    }}
