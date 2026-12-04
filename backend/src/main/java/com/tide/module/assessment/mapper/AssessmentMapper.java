package com.tide.module.assessment.mapper;

import com.tide.module.assessment.entity.Assessment;
import com.tide.module.assessment.entity.AssessmentAnswer;
import com.tide.module.assessment.entity.AssessmentResult;
import com.tide.module.assessment.entity.ScaleDefinition;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 测评 Mapper。
 *
 * <p>{@code scale_definition} 是全局配置（没有 userId），其余三张是用户数据，
 * 查询一律带 userId 或经 assessment 归属校验。
 */
@Mapper
public interface AssessmentMapper {

    // ---------- 量表配置 ----------

    List<ScaleDefinition> selectEnabledScales(@Param("age") int age);

    ScaleDefinition selectScaleByCode(@Param("code") String code);

    // ---------- 一次测评 ----------

    int insertAssessment(Assessment a);

    Assessment selectAssessment(@Param("userId") Long userId, @Param("id") Long id);

    int updateStatus(@Param("userId") Long userId,
                     @Param("id") Long id,
                     @Param("status") String status,
                     @Param("submittedAt") java.time.LocalDateTime submittedAt);

    /** 最近一次已提交的测评，用于 FR-32「7 天内重复测评」提示 */
    Assessment selectLatestSubmitted(@Param("userId") Long userId,
                                     @Param("scaleCode") String scaleCode);

    /**
     * 最近一份未提交的草稿。
     *
     * <p>有草稿就要接着答，不能让用户点开量表就得到一份空卷——
     * 那样上次的作答仍在库里，却再也对不上任何 assessmentId。
     */
    Assessment selectLatestDraft(@Param("userId") Long userId,
                                 @Param("scaleCode") String scaleCode);

    // ---------- 作答 ----------

    /**
     * 批量写入作答。
     *
     * <p>用 {@code ON DUPLICATE KEY UPDATE} 而不是「先删后插」：
     * 续答时前端会重发整份答案，先删后插会让两个并发请求互相删掉对方的写入，
     * 唯一键 UPSERT 则是幂等的——重复提交同一份答案，结果不变。
     */
    int upsertAnswers(@Param("list") List<AssessmentAnswer> list);

    List<AssessmentAnswer> selectAnswers(@Param("assessmentId") Long assessmentId);

    int countAnswers(@Param("assessmentId") Long assessmentId);

    // ---------- 结果 ----------

    int insertResult(AssessmentResult r);

    AssessmentResult selectResultByAssessment(@Param("userId") Long userId,
                                              @Param("assessmentId") Long assessmentId);

    /**
     * 同一量表的历史结果。
     *
     * <p>这条查询支撑 FR-32 的趋势图，走 {@code idx_user_scale_time}。
     */
    List<AssessmentResult> selectHistory(@Param("userId") Long userId,
                                         @Param("scaleCode") String scaleCode,
                                         @Param("limit") int limit);

    /** 用户做过的量表编码列表，供历史页分组 */
    List<String> selectDistinctScaleCodes(@Param("userId") Long userId);

    /** 按量表的最近一次结果，供仪表盘「最近测评分级」（FR-40） */
    List<AssessmentResult> selectLatestPerScale(@Param("userId") Long userId,
                                                @Param("codes") Collection<String> codes);
}
