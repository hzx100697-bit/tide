package com.tide.module.record.mapper;

import com.tide.module.record.entity.MoodColor;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 心情色彩 Mapper。
 *
 * <p>与 {@link MoodRecordMapper} 同一条规则：<b>查询必须带 userId</b>。
 * 这条约束不能靠「上层肯定传对了」，一旦有一处漏掉，
 * 用户就能拿到别人的心情颜色——那是最私密的数据之一。
 */
@Mapper
public interface MoodColorMapper {

    int insert(MoodColor color);

    /** 按记录 id 取，用于详情 */
    MoodColor selectByRecordId(@Param("userId") Long userId,
                               @Param("moodRecordId") Long moodRecordId);

    /**
     * 按一批记录 id 批量取。
     *
     * <p>列表页一次要显示几十条记录，逐条查颜色就是典型的 N+1。
     * 用 IN 一次取回，在内存里按 moodRecordId 分组。
     */
    List<MoodColor> selectByRecordIds(@Param("userId") Long userId,
                                      @Param("recordIds") Collection<Long> recordIds);

    /** 用户自定义命名（FR-10 第 7 步） */
    int updateCustomName(@Param("userId") Long userId,
                         @Param("id") Long id,
                         @Param("colorName") String colorName);

    /** 软删除 */
    int softDeleteByRecordId(@Param("userId") Long userId,
                             @Param("moodRecordId") Long moodRecordId);
}
