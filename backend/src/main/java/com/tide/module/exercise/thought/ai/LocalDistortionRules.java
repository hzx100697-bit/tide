package com.tide.module.exercise.thought.ai;

import com.tide.module.exercise.thought.entity.DistortionTag;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 认知扭曲的本地规则识别（FR-20 的降级路径）。
 *
 * <p><b>为什么一定要有这条降级路径</b>：
 * 扭曲识别是七栏记录的核心一步，如果它依赖模型可用性，那么
 * 「AI 维护中」就等于「今天做不了思维记录」。而思维记录恰恰是
 * 用户情绪最糟时最需要的东西——把最需要的能力挂在最不稳定的依赖上，是设计错误。
 *
 * <p>这符合 FR-69 定下的底线：基础查询不调模型、断网可用。
 * 模型只是把结果做得更细，不该是唯一入口。
 *
 * <p><b>规则的局限也要说清</b>：关键词匹配看不出语境。
 * 「我从来没有做成过一件事」命中「以偏概全」是对的；
 * 但「他说他从来没有爱过我」只是转述别人的话，也会命中。
 * 所以这里的输出一律标 {@code source=RULE}，文案用「可能」，
 * 由用户自己判断要不要采纳——规则负责给候选，判断权在用户。
 */
@Component
public class LocalDistortionRules {

    /**
     * 每个扭曲的触发词。
     *
     * <p>选词三原则：
     * <ol>
     *   <li>选 CBT 里最典型的语言标记，不选语义宽泛的词。
     *       「总是」「从不」「永远」是绝对化思维的经典标记，命中率高且误判低；</li>
     *   <li>不用单个字的词（如「该」），否则几乎每句话都会命中；</li>
     *   <li>每类给 3~5 个，多了会互相污染，少了会漏。</li>
     * </ol>
     */
    private static final Map<String, List<String>> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put("allornothing", List.of(
                "要么", "全都毁了", "彻底失败", "完全失败", "一点用都没有", "非黑即白",
                "全都不行", "一个都不", "不是成功就是失败"));
        KEYWORDS.put("overgeneral", List.of(
                "总是", "从来", "永远", "每次都", "所有人都", "没有人", "一向",
                "一直", "什么都不是", "每次都这样", "就没有一次"));
        KEYWORDS.put("filter", List.of(
                "只记得", "光盯着", "就那一句", "别的都不算", "只看到", "只想着"));
        KEYWORDS.put("discount", List.of(
                "只是运气", "碰巧", "不算什么", "谁都能", "侥幸", "没什么了不起",
                "谁都做得到", "不值得", "换谁都可以"));
        // 「读心」是最常出现的一种：用户把自己的猜测当成对方的想法。
        // 「不在乎」「看不上」「觉得我」这类说法在记录里出现频率很高，
        // 漏掉它们会让规则在最需要的时候一句话都说不出
        KEYWORDS.put("jump", List.of(
                "肯定是", "一定觉得", "就是针对我", "说明他", "意味着他们", "猜到",
                "不在乎", "看不上", "肯定不", "一定不", "觉得我很", "根本不喜欢"));
        KEYWORDS.put("magnify", List.of(
                "完了", "糟透了", "灾难", "无法挽回", "一辈子都", "全毁了",
                "完蛋", "没救了", "天要塌"));
        KEYWORDS.put("should", List.of(
                "应该", "必须", "不该", "非得", "一定要", "本来就应该", "必须得"));
        KEYWORDS.put("label", List.of(
                "我就是个", "我是个废物", "我是失败者", "我这种人", "天生就", "就是笨",
                "我真没用", "废物一个"));
        KEYWORDS.put("blame", List.of(
                "都是我的错", "因为我", "怪我", "我害的", "如果我没有", "全怪我"));
        // 「我感觉…所以…」是把情绪当证据。只收这个结构，
        // 不收单独一个「我觉得」——那几乎每句话都有，收了等于每句都能命中
        KEYWORDS.put("emotional", List.of(
                "我感觉", "我觉得很糟", "心里发慌", "所以肯定", "直觉告诉",
                "感觉就是", "直觉说"));
    }

    /**
     * 识别。
     *
     * <p>按「命中的关键词数」排序，最多返回 3 个。
     * 只返回 3 个是产品判断：一次列出七八种扭曲，用户会直接关掉页面。
     * 指出最可能的三种，让人有「确实是这样」的空间，比穷举有用。
     *
     * <p>同一段话命中多个关键词时按命中数降序；命中数相同按字典顺序（sort_no），
     * 保证同一段输入每次返回的顺序一致——顺序抖动会让用户以为结果变了。
     */
    public List<Hit> detect(String text, List<DistortionTag> tags) {
        if (text == null || text.isBlank() || tags == null || tags.isEmpty()) {
            return List.of();
        }
        String t = text.trim();

        List<Hit> hits = new ArrayList<>();
        for (DistortionTag tag : tags) {
            List<String> words = KEYWORDS.get(tag.getCode());
            if (words == null) {
                continue;
            }
            List<String> matched = new ArrayList<>();
            for (String w : words) {
                if (t.contains(w)) {
                    matched.add(w);
                }
            }
            if (!matched.isEmpty()) {
                hits.add(new Hit(tag.getCode(), tag.getName(), matched.size(), matched));
            }
        }

        hits.sort((a, b) -> {
            if (b.matchedCount() != a.matchedCount()) {
                return b.matchedCount() - a.matchedCount();
            }
            return Integer.compare(sortOf(tags, a.code()), sortOf(tags, b.code()));
        });

        return hits.size() > 3 ? hits.subList(0, 3) : hits;
    }

    private int sortOf(List<DistortionTag> tags, String code) {
        for (DistortionTag t : tags) {
            if (t.getCode().equals(code)) {
                return t.getSortNo() == null ? Integer.MAX_VALUE : t.getSortNo();
            }
        }
        return Integer.MAX_VALUE;
    }

    /**
     * 一条命中结果。
     *
     * @param matchedCount 命中的关键词个数，越大越可能是主因
     * @param matchedWords 命中的具体词，回给用户看，让判断有依据
     */
    public record Hit(String code, String name, int matchedCount, List<String> matchedWords) {
    }
}
