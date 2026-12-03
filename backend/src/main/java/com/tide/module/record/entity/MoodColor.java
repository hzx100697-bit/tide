package com.tide.module.record.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 心情色彩混合结果（FR-10 第 7、8 步）。
 *
 * <p>与 {@link MoodRecord} <b>一对零或一</b>：用户可以不选颜色只记情绪，
 * 所以这张表是独立表而不是塞进 mood_record 的字段。
 * 拆开的好处是「没选颜色」这个状态在数据上是干净的（没有行），
 * 而不是「有一行但字段全空」——后者会让所有查询都要判空。
 *
 * <p>{@code mixConfig} 存原始输入：哪几个色、各自权重。
 * 必须存，否则用户下周回来问「我这杯紫色是怎么调出来的」，
 * 系统答不出来，只能给一个十六进制码，等于没回答。
 * 存 JSON 而非另开一张关联表，是因为这份数据只被整体读写、从不按色块查询。
 */
@Data
public class MoodColor {

    private Long id;
    private Long userId;
    private Long moodRecordId;

    /** 混合后的最终颜色，形如 #a1b2c3 */
    private String colorHex;

    /** 用户自定义命名，如「雨后的青苔色」。非空时优先于系统色名展示 */
    private String colorName;

    /** 系统匹配到的色名，如「竹青」。与 colorName 分开存，改名不丢原始结果 */
    private String autoName;

    /** 混合配方（JSON）：[{"hex":"#e8a87c","weight":1},...] */
    private String mixConfig;

    private LocalDateTime createdAt;
    private Integer deleted;
}
