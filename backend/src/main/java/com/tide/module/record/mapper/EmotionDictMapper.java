package com.tide.module.record.mapper;

import com.tide.module.record.entity.EmotionDict;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 情绪字典 Mapper。
 *
 * <p>字典是全局公共数据，不含用户信息，因此这里的方法<b>不带 userId 条件</b>——
 * 这与 {@link MoodRecordMapper} 的规则正好相反。判断标准是「这行数据属于谁」，
 * 而不是「一律加 userId 更保险」：给公共字典加上用户过滤只会让它查不出东西。
 */
@Mapper
public interface EmotionDictMapper {

    /** 取全部启用项（大类与细分词一起取，由 Service 组装成两层） */
    List<EmotionDict> selectAllEnabled();

    /** 取全部大类 */
    List<EmotionDict> selectCategories();

    /** 按 id 取，用于校验用户提交的 emotionId 是否真实存在且是大类 */
    EmotionDict selectById(@Param("id") Long id);

    /** 按 code 取大类，用于把大类折算成 1~10 的效价分 */
    EmotionDict selectCategoryByCode(@Param("code") String code);
}
