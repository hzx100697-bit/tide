package com.tide.module.record.vo;

import lombok.Data;

import java.util.List;

/**
 * 情绪大类出参，内含细分词列表（FR-09 维度①②）。
 *
 * <p>为什么嵌套返回、而不是让前端查两次：
 * 页面上是「先点大类、再出细分词」的两段式选择，如果分成两个接口，
 * 用户点一次大类就要多一次网络往返，弱网下会明显卡顿。
 * 字典总共几十行，一次全取回本地，交互就是瞬时的。
 */
@Data
public class EmotionCategoryVO {

    private Long id;
    private String code;

    /** 中文名，如「焦虑」 */
    private String name;

    /**
     * 这个大类下的细分词，如「紧张」「心慌」。
     *
     * <p>不含 valence / arousal：那两个字段是给颜色计算用的，
     * 对用户来说是噪音，没必要出现在接口里——不展示的东西就不要传输，
     * 否则前端同学迟早会问「这几个数字是什么意思」。
     */
    private List<Word> words;

    @Data
    public static class Word {
        private Long id;
        private String code;
        private String name;
    }
}
