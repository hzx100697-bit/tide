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
 */
@Data
public class MoodRecordVO {

    private Long id;
    private LocalDate recordDate;
    private Integer moodScore;
    private Integer intensity;
    private String note;

    public static MoodRecordVO of(MoodRecord e) {
        MoodRecordVO v = new MoodRecordVO();
        v.id = e.getId();
        v.recordDate = e.getRecordDate();
        v.moodScore = e.getMoodScore();
        v.intensity = e.getIntensity();
        v.note = e.getNote();
        return v;
    }
}
