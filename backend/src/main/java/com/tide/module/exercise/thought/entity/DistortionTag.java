package com.tide.module.exercise.thought.entity;

import lombok.Data;

/**
 * 认知扭曲字典（FR-20 的学习库，对应 {@code distortion_tag} 表）。
 *
 * <p>十个编码是 CBT 里最常被引用的那一组（Burns 的清单简化版）：
 * 非黑即白、以偏概全、心理过滤、否定正面、妄下结论、放大与缩小、
 * 应该式、贴标签、归罪于己、情绪化推理。
 *
 * <p>字典是<b>只读配置</b>：不由用户创建，也不随用户数据变化。
 * 所以这张表没有 userId，也没有软删除——它是内容，不是用户数据。
 */
@Data
public class DistortionTag {

    private Long id;

    /** 编码，如 {@code allornothing}。与自助索引的 dist_* 编码对应 */
    private String code;

    /** 中文名，如「非黑即白」 */
    private String name;

    /** 一句话定义 */
    private String definition;

    /** 例句，用「」包裹用户会说的话 */
    private String example;

    /** 一个可以立刻做的小练习 */
    private String practice;

    /**
     * 3 个自查问句（JSON 数组字符串）。
     *
     * <p>为什么问句要做成可回答的形式（「有没有哪一次不是这样？」）
     * 而不是「思考一下是否存在过度概括」：后者的答案永远是「嗯」。
     * 一个能被回答的问句才能推动认知松动。
     */
    private String questions;

    private Integer sortNo;
    private Integer enabled;
}
