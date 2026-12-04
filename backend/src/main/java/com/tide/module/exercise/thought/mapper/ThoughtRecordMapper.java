package com.tide.module.exercise.thought.mapper;

import com.tide.module.exercise.thought.entity.ThoughtEmotion;
import com.tide.module.exercise.thought.entity.ThoughtRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 七栏思维记录 Mapper。
 *
 * <p>与心情记录同一条底线：<b>所有查询都带 userId</b>。
 * 思维记录比心情记录更敏感——里面写着「我当时脑子里想的是什么」，
 * 一旦越权读到，等于直接看到别人的内心独白。
 */
@Mapper
public interface ThoughtRecordMapper {

    int insert(ThoughtRecord record);

    /** 更新七栏内容。只允许改自己的，条件里带 userId 与 version */
    int update(ThoughtRecord record);

    /** 只更新扭曲标记与 AI 标记，供 FR-20 分析接口使用 */
    int updateDistortions(@Param("userId") Long userId,
                          @Param("id") Long id,
                          @Param("distortionCodes") String distortionCodes,
                          @Param("aiSuggested") Integer aiSuggested);

    List<ThoughtRecord> selectPage(@Param("userId") Long userId,
                                   @Param("offset") int offset,
                                   @Param("size") int size);

    long countByUser(@Param("userId") Long userId);

    ThoughtRecord selectByUserAndId(@Param("userId") Long userId,
                                    @Param("id") Long id);

    int softDelete(@Param("userId") Long userId,
                   @Param("id") Long id,
                   @Param("version") int version);

    // ---- 情绪条目 ----

    int insertEmotions(@Param("list") List<ThoughtEmotion> list);

    /**
     * 批量取情绪条目。
     *
     * <p>调用方必须保证 {@code recordIds} 非空：{@code IN ()} 是非法 SQL。
     * 这条约束写在注释里而不是靠调用方记得，因为「新用户第一次打开列表」
     * 恰好就是空集合，属于必然会走到的分支。
     */
    List<ThoughtEmotion> selectEmotionsByRecordIds(@Param("recordIds") Collection<Long> recordIds);

    int deleteEmotionsByRecordId(@Param("thoughtRecordId") Long thoughtRecordId);

    /**
     * 回填「练习后」的强度。
     *
     * <p>按情绪名定位而不是按 id：用户回访时前端手里是 VO，
     * 里面只有名字与强度，没有 emotion_item 的主键。
     * 为了一个回填操作先去查一次 id，是多余的往返。
     */
    int updateEmotionAfter(@Param("thoughtRecordId") Long thoughtRecordId,
                           @Param("emotionName") String emotionName,
                           @Param("intensityAfter") Integer intensityAfter);
}
