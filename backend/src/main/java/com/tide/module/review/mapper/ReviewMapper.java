package com.tide.module.review.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 仪表盘聚合查询（FR-40）。
 *
 * <p>全部是聚合查询、全部带 userId。这里不做任何明细返回——
 * 仪表盘要的是「最近怎么样」，不是「每一条是什么」。
 */
@Mapper
public interface ReviewMapper {

    /**
     * 有记录的所有日期（倒序），用于算连续记录天数。
     *
     * <p>FR-42 的口径是「每日有<b>任一</b>记录即计打卡」，
     * 所以这里取三张表的并集：心情、日记、思维记录。
     * 只算心情记录的话，用户写了日记却没记心情那天会被判成断签——
     * 而他明明来过。
     */
    List<LocalDate> selectActiveDates(@Param("userId") Long userId,
                                      @Param("from") LocalDate from);

    /**
     * 每日情绪数据。
     *
     * <p>颜色取当天最后一条记录的颜色：一天可能有早中晚三条，
     * 取最后的那个更接近「这一天结束时是什么样」。
     * 用相关子查询而不是 GROUP BY 里挑，是因为 GROUP BY 下
     * 无法保证挑到的是「最后一条」还是任意一条。
     */
    List<Map<String, Object>> selectDailySeries(@Param("userId") Long userId,
                                                @Param("from") LocalDate from);

    /** 情绪大类分布，用于「最近最常出现的情绪」 */
    List<Map<String, Object>> selectEmotionDistribution(@Param("userId") Long userId,
                                                        @Param("from") LocalDate from,
                                                        @Param("limit") int limit);

    /** 今日最后一条心情记录（含色彩），用于「今日心情色」 */
    Map<String, Object> selectTodayMood(@Param("userId") Long userId,
                                        @Param("today") LocalDate today);

    /** 区间内有记录的天数 */
    int countRecordDays(@Param("userId") Long userId, @Param("from") LocalDate from);

    /** 区间内思维记录条数 */
    int countThoughtRecords(@Param("userId") Long userId, @Param("from") LocalDate from);

    /** 待办的行为激活计划（FR-22）。未实现时返回空列表，不伪造数据 */
    List<Map<String, Object>> selectPendingActivities(@Param("userId") Long userId,
                                                      @Param("limit") int limit);

    /** 睡眠效率均值（FR-16）。没有睡眠日志时返回 null，前端不显示这一块 */
    Double avgSleepEfficiency(@Param("userId") Long userId, @Param("from") LocalDate from);
}
