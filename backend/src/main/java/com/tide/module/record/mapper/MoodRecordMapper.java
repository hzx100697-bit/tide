package com.tide.module.record.mapper;

import com.tide.module.record.entity.MoodRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 心情记录 Mapper。
 *
 * <p><b>所有查询方法都必须带 userId 条件</b>——这是防水平越权的最后一道闸。
 * 不能依赖 Service 层传对参数，也不要写成 {@code selectById(id)} 再由上层比对，
 * 因为上层漏判就全线失守。让「不传 userId 就查不出数据」成为 SQL 的物理约束。
 */
@Mapper
public interface MoodRecordMapper {

    int insert(MoodRecord record);

    /** 分页查询，固定带 userId */
    List<MoodRecord> selectPage(@Param("userId") Long userId,
                                @Param("offset") int offset,
                                @Param("size") int size);

    long countByUser(@Param("userId") Long userId);

    /**
     * 按「用户 + 日期 + 时段」取单条，用于重复校验。
     *
     * <p>必须带 slot：FR-09 允许一天多条，「今天早上已经记过」不应阻止用户记晚上。
     * 旧签名只有日期，会把「早上记了」误判成「今天不能再记」。
     */
    MoodRecord selectByUserDateSlot(@Param("userId") Long userId,
                                    @Param("recordDate") LocalDate recordDate,
                                    @Param("slot") String slot);

    /** 按用户 + id 取，防止改到别人的记录 */
    MoodRecord selectByUserAndId(@Param("userId") Long userId,
                                 @Param("id") Long id);

    /** 最近 N 天，用于首页连续天数与日历着色 */
    List<MoodRecord> selectRecent(@Param("userId") Long userId,
                                  @Param("days") int days);

    /** 软删除，条件里带 userId 与 version（乐观锁） */
    int softDelete(@Param("userId") Long userId,
                   @Param("id") Long id,
                   @Param("version") int version);
}
