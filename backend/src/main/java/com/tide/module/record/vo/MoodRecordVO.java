package com.tide.module.record.vo;

import com.tide.module.record.entity.MoodRecord;
import lombok.Data;

import java.time.LocalDate;

/**
 * 心情记录出参（3.3 节 DTO/Entity/VO 三分）。
 *
 * <p>只暴露前端渲染需要的字段。{@code deleted}、{@code version}
 * 属于存储细节，一旦出现在响应里，前端就可能写出依赖它的逻辑，
 * 后续改存储结构时会牵连前端。
 *
 * <p>{@code moodScore} 仍然返回，但前端不该再拿它做输入或主要展示——
 * 它是从大类折算出的派生值，只为兼容旧的趋势图。
 * 新代码请读 {@code emotionId} / {@code emotionName} / {@code emotionWord}。
 */
@Data
public class MoodRecordVO {

    private Long id;
    private LocalDate recordDate;

    /** 情绪大类 id */
    private Long emotionId;

    /**
     * 情绪大类中文名，如「焦虑」。
     *
     * <p>直接在这里给名字，而不是让前端拿 id 去字典里查：
     * 列表页要显示几十条记录，前端逐条查字典既费事又容易漏；
     * 更重要的是，字典文案以后改了，这条历史记录显示的会是「现在的名字」，
     * 而这一点在页面上无法区分，索性由后端统一给出，行为一致。
     */
    private String emotionName;

    /** 细分情绪词，如「心慌」，可能为空 */
    private String emotionWord;

    /** 时段编码：MORNING / NOON / EVENING / DAY */
    private String slot;

    /** 时段中文名，如「早上」。让前端不必维护一份编码到中文的映射 */
    private String slotLabel;

    /** 强度 0~100 */
    private Integer intensity;

    private String note;

    /** 派生值，1~10，仅供旧趋势图使用 */
    @Deprecated
    private Integer moodScore;

    /**
     * 心情色彩（FR-10）。没选颜色时为 null。
     *
     * <p>前端用它渲染潮汐色块——不是显示一个色值，而是画出当天的海面。
     * 所以必须带 intensity 相关的语义信息（在这里就是记录本身的 intensity），
     * 光有 hex 画不出「今天过得多满」。
     */
    private MoodColorVO color;

    @Data
    public static class MoodColorVO {
        /** 混合后的颜色，形如 #a1b2c3 */
        private String hex;

        /** 系统匹配到的色名，如「竹青」 */
        private String autoName;

        /** 用户自定义名，非空时前端应优先展示它 */
        private String customName;

        /** 情绪语义，如「稳、有生机」 */
        private String meaning;

        /** 解读文案 */
        private String interpretation;

        /**
         * 混合配方。前端「重新调一次这个颜色」时需要，
         * 也用于向用户解释「你这杯紫是这三个色调出来的」。
         */
        private java.util.List<java.util.Map<String, Object>> ingredients;
    }

    public static MoodRecordVO of(MoodRecord e) {
        MoodRecordVO v = new MoodRecordVO();
        v.id = e.getId();
        v.recordDate = e.getRecordDate();
        v.emotionId = e.getEmotionId();
        v.emotionWord = e.getEmotionWord();
        v.slot = e.getSlot();
        v.intensity = e.getIntensity();
        v.note = e.getNote();
        v.moodScore = e.getMoodScore();
        return v;
    }
}
