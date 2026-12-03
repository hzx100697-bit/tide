package com.tide.module.record.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 每日心情记录，对应 mood_record 表（6.2 节），四维模型见 FR-09。
 *
 * <p><b>唯一键已从 {@code uk_user_date} 换成 {@code uk_user_date_slot}</b>：
 * FR-09 要求「每日可多条（早/中/晚各一次）」，原先的「一天一条」约束会把
 * 早上的记录和晚上的记录判成重复。新键引入 {@code slot}（时段）作为区分维度，
 * 使「同一天、不同时段」可以各自存在一条。
 *
 * <p>把 {@code deleted} 放进唯一键同样是必要的：软删除后同一时段可再建一条，
 * 若唯一键不含该列，删除后重建会撞唯一键失败。
 *
 * <p><b>{@code moodScore} 的角色变了</b>，这一点容易误解：
 * 它原本是用户直接选的 1~10 分，现在改为由「情绪大类」折算出来的效价分，
 * 只服务于旧的趋势图与日历着色逻辑。前端不再让用户填它。
 * 真正表达「用户选了什么」的是 {@code emotionId} + {@code emotionWord}。
 */
@Data
public class MoodRecord {

    private Long id;
    private Long userId;
    private LocalDate recordDate;

    /**
     * 情绪大类 id，指向 {@code emotion_dict} 中 {@code parent_id IS NULL} 的行。
     *
     * <p>存 id 而不是存大类名字符串：名字会因文案调整而改，
     * 改一次就要批量更新历史记录，且改完无法区分「当时叫这个名字」与「现在叫这个名字」。
     */
    private Long emotionId;

    /**
     * 细分情绪词，如「心慌」。
     *
     * <p>这里存的是<b>文本</b>而非 id，是有意为之：细分词属于用户的自我描述，
     * 用户可能想写字典里没有的词。存文本不会因为字典删词而让历史记录失去内容。
     * 字典只用于「给候选」，不作为唯一事实来源。
     */
    private String emotionWord;

    /**
     * 时段：MORNING / NOON / EVENING / DAY。
     *
     * <p>用字符串而非 tinyint，是为了让直接读库时能看懂。
     * 取值收敛由 Service 层校验，不靠数据库 ENUM——
     * ENUM 加值要 ALTER TABLE，在迁移脚本里是件麻烦事。
     */
    private String slot;

    /**
     * 同一时段内是否为「主记录」（FR-09 规则：同一时刻仅一条主记录，其余为补充）。
     *
     * <p>当前实现里，同一时段本来就被唯一键限制成只能有一条，
     * 所以该字段恒为 1。保留它是因为规则里明确了「主记录」这个概念，
     * 未来若要允许同一时段追加补充记录，只需放开唯一键、用这个字段区分主次。
     */
    private Integer isPrimary;

    /**
     * 1~10 的效价折算分，由情绪大类推导，不再由用户直接填写。
     *
     * @deprecated 语义已变更为「派生值」。新代码请读 {@link #emotionId}。
     */
    @Deprecated
    private Integer moodScore;

    /** 强度 0~100。0 表示几乎没感觉，100 表示强烈到占据全部注意力 */
    private Integer intensity;

    private String note;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 软删除标记，不返回前端 */
    private Integer deleted;

    /** 乐观锁版本号，不返回前端 */
    private Integer version;
}
