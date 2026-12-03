package com.tide.module.exercise.selfindex;

import lombok.Data;

import java.util.List;

/** 自助索引条目（FR-69）。三块索引共用同一结构，用 kind 区分。 */
@Data
public class SelfIndexItem {

    /** EMOTION 情绪词 / DISTORTION 认知扭曲 / PRACTICE 练习入口 */
    private String kind;

    /** 唯一标识，点击后按此进入详情 */
    private String code;

    /** 展示名，如「焦虑」「以偏概全」「4-7-8 呼吸」 */
    private String title;

    /** 一句话说明：这是什么 */
    private String summary;

    /** 成因或线索，帮助用户把感受对上号 */
    private String clue;

    /** 指向的动作：一个 3 分钟内能做完的微练习 */
    private String microAction;

    /** 检索用的别名与拼音首字母，不对外展示 */
    private List<String> aliases;
}
