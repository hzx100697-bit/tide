package com.tide.module.exercise.thought.ai;

import com.tide.module.exercise.thought.entity.DistortionTag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地扭曲规则测试。
 *
 * <p>这类「关键词 → 分类」的代码最容易出的问题不是报错，而是<b>悄悄失灵</b>：
 * 少写一个词、排序写反、返回空列表，页面上只是「没识别出来」，
 * 看起来像「这段文字确实没有扭曲」，没人会去查。
 * 所以这里重点钉三件事：能命中、不乱命中、顺序稳定。
 */
class LocalDistortionRulesTest {

    private final LocalDistortionRules rules = new LocalDistortionRules();

    /** 与 V2__seed.sql 一致的十类，顺序也一致（sort_no 1~10） */
    private static List<DistortionTag> tags() {
        List<DistortionTag> list = new ArrayList<>();
        list.add(tag("allornothing", "非黑即白", 1));
        list.add(tag("overgeneral", "以偏概全", 2));
        list.add(tag("filter", "心理过滤", 3));
        list.add(tag("discount", "否定正面", 4));
        list.add(tag("jump", "妄下结论", 5));
        list.add(tag("magnify", "放大与缩小", 6));
        list.add(tag("should", "应该式", 7));
        list.add(tag("label", "贴标签", 8));
        list.add(tag("blame", "归罪于己", 9));
        list.add(tag("emotional", "情绪化推理", 10));
        return list;
    }

    private static DistortionTag tag(String code, String name, int sortNo) {
        DistortionTag t = new DistortionTag();
        t.setCode(code);
        t.setName(name);
        t.setSortNo(sortNo);
        t.setDefinition("定义-" + name);
        return t;
    }

    @Test
    @DisplayName("典型的以偏概全能被识别出来")
    void detectsOvergeneralization() {
        List<LocalDistortionRules.Hit> hits =
                rules.detect("我从来没有做成过一件事，每次都一样", tags());

        assertFalse(hits.isEmpty(), "这句话里有「从来」「每次」，必须命中");
        LocalDistortionRules.Hit top = hits.get(0);
        assertEquals("overgeneral", top.code());
        assertTrue(top.matchedWords().contains("从来"));
        assertTrue(top.matchedWords().contains("每次都"));
    }

    @Test
    @DisplayName("多个关键词命中时排在最前，不是按字典顺序")
    void sortsByMatchedCount() {
        // 「总是」「永远」「从来」三个词都命中以偏概全；「应该」只命中应该式一个
        List<LocalDistortionRules.Hit> hits =
                rules.detect("我应该做到，因为我总是失败，永远做不好，从来没有例外", tags());

        assertFalse(hits.isEmpty());
        assertEquals("overgeneral", hits.get(0).code(),
                "命中 3 个词的应当排在命中 1 个词的前面");
        assertTrue(hits.get(0).matchedCount() >= 2);
    }

    @Test
    @DisplayName("最多返回 3 条")
    void capsAtThree() {
        String text = "要么全毁，我总是失败，只记得那句批评，只是运气，肯定是针对我，"
                + "完了，我应该，我就是个废物，都是我的错，我感觉很糟，所以肯定";

        List<LocalDistortionRules.Hit> hits = rules.detect(text, tags());

        assertTrue(hits.size() <= 3, "一次列七八种扭曲，用户会直接关掉页面");
    }

    @Test
    @DisplayName("中性描述不该乱命中")
    void doesNotOverTrigger() {
        List<LocalDistortionRules.Hit> hits =
                rules.detect("今天下午和朋友一起吃了饭，聊了工作上的事", tags());

        assertTrue(hits.isEmpty(),
                "这句话没有任何绝对化或评价性表达，命中就是误报。"
                        + "误报比漏报更伤——它会让人不再信任这个功能");
    }

    @Test
    @DisplayName("空内容返回空列表而不是抛异常")
    void handlesBlank() {
        assertTrue(rules.detect(null, tags()).isEmpty());
        assertTrue(rules.detect("", tags()).isEmpty());
        assertTrue(rules.detect("   ", tags()).isEmpty());
        // 字典为空时也不该崩
        assertTrue(rules.detect("我总是失败", List.of()).isEmpty());
    }

    @Test
    @DisplayName("同一段输入多次调用，结果顺序必须一致")
    void orderIsStable() {
        String text = "要么全毁，我总是失败，都是我的错";
        List<LocalDistortionRules.Hit> a = rules.detect(text, tags());
        List<LocalDistortionRules.Hit> b = rules.detect(text, tags());

        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i).code(), b.get(i).code(),
                    "顺序抖动会让用户以为结果变了，实际算法没变");
        }
    }

    @Test
    @DisplayName("转述别人的话也会命中——这是规则的已知局限，必须在文档里承认")
    void knownLimitationQuotedSpeech() {
        // 「他说他从来没有爱过我」只是转述，不是用户自己的绝对化思维，
        // 但关键词匹配看不出区别。这个测试不是在验证「正确」，
        // 而是在把这个局限固定下来：只要它还命中，就说明降级结果需要
        // 用「可能」的措辞，并且必须让用户自己采纳与否决。
        List<LocalDistortionRules.Hit> hits = rules.detect("他说他从来没有爱过我", tags());

        assertFalse(hits.isEmpty());
    }

    @Test
    @DisplayName("每条命中都带可展示的中文名")
    void everyHitHasName() {
        List<LocalDistortionRules.Hit> hits =
                rules.detect("我必须做好，我这种人就是不行，都是我的错", tags());

        assertFalse(hits.isEmpty());
        for (LocalDistortionRules.Hit h : hits) {
            assertNotNull(h.name());
            assertFalse(h.name().isBlank(), "只有编码没有中文名，前端会显示空标签");
        }
    }

    @Test
    @DisplayName("「他根本不在乎我」要能被识别——读心是最常见的一种")
    void detectsMindReading() {
        // 这句话里没有任何「总是/从来」这类绝对化词，最早的关键词表完全命中不了，
        // 而这恰恰是用户在关系里最常写的一句。规则漏掉它，等于在最需要的时候
        // 什么也不说，用户会以为这个功能坏了
        List<LocalDistortionRules.Hit> hits =
                rules.detect("他根本不在乎我，我对他来说什么都不是", tags());

        assertFalse(hits.isEmpty(), "常见的读心式表达不该一条都命中不了");
        // 不要求排第一：这句话里「什么都不是」也是过度概括，两者都成立。
        // 规则只负责把候选摆出来，排序按命中词数、同分按字典序，是稳定的
        assertTrue(hits.stream().anyMatch(h -> "jump".equals(h.code())),
                "「他不在乎我」是把猜测当事实，属于读心");
    }

    @Test
    @DisplayName("只写「我觉得」不算命中情绪化推理")
    void plainFeelingIsNotEmotionalReasoning() {
        // 「我觉得」几乎每句话都有，收进关键词会让任何输入都命中情绪化推理，
        // 这个标签也就失去了信息量
        List<LocalDistortionRules.Hit> hits = rules.detect("我觉得今天有点累，想早点睡", tags());

        assertTrue(hits.stream().noneMatch(h -> "emotional".equals(h.code())),
                "只是陈述感受，不是「用感受当证据」");
    }
}
