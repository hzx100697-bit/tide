package com.tide.module.exercise.thought.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.result.PageResult;
import com.tide.module.exercise.thought.dto.ThoughtRecordCreateDTO;
import com.tide.module.exercise.thought.entity.DistortionTag;
import com.tide.module.exercise.thought.entity.ThoughtEmotion;
import com.tide.module.exercise.thought.entity.ThoughtRecord;
import com.tide.module.exercise.thought.mapper.DistortionTagMapper;
import com.tide.module.exercise.thought.mapper.ThoughtRecordMapper;
import com.tide.module.exercise.thought.service.ThoughtRecordService;
import com.tide.module.exercise.thought.vo.ThoughtRecordVO;
import com.tide.module.minor.service.MinorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 七栏思维记录服务（FR-19）。
 *
 * <p><b>四处刻意的处理</b>：
 * <ol>
 *   <li><b>情境与自动思维是「或」不是「与」</b>。需求书 FR-19 规则原文
 *       「情境或自动思维至少填一项」。两者都必填等于替用户加了一条需求书没有的限制；</li>
 *   <li><b>允许只写一两栏</b>。「每步可暂存」写在需求书的交互栏里，
 *       逼用户一次写完七栏的结果是一条都不写；</li>
 *   <li><b>扭曲编码要过字典校验</b>。前端可能传来字典里没有的编码（旧缓存、手改请求）。
 *       不校验就存进去，之后翻译成中文名时查不到，页面上会出现空白标签；</li>
 *   <li><b>情绪条目改「先删后插」</b>。用户改的是「这条记录有哪几种情绪」这个整体，
 *       不是某一条情绪的字段。逐条 diff 的复杂度在这里换不来收益。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThoughtRecordServiceImpl implements ThoughtRecordService {

    private final ThoughtRecordMapper thoughtRecordMapper;
    private final DistortionTagMapper distortionTagMapper;
    private final ObjectMapper objectMapper;
    private final MinorService minorService;

    /** 来源的合法取值。传其他值一律回落 USER，不报错——它只是一个统计维度 */
    private static final List<String> VALID_SOURCES = List.of("USER", "TEMPLATE", "AI");

    @Override
    @Transactional
    public ThoughtRecordVO create(Long userId, ThoughtRecordCreateDTO dto) {
        // FR-45：未成年人的时段与时长限制必须在服务端判，前端提示可被绕过
        minorService.assertCanWrite(userId);
        requireAtLeastOne(dto);

        ThoughtRecord record = new ThoughtRecord();
        record.setUserId(userId);
        applyFields(record, dto);
        record.setAiSuggested(Boolean.TRUE.equals(dto.getAiSuggested()) ? 1 : 0);

        thoughtRecordMapper.insert(record);
        saveEmotions(record.getId(), dto.getEmotions());

        return buildVO(record, dto.getEmotions(), loadTagMap());
    }

    @Override
    @Transactional
    public ThoughtRecordVO update(Long userId, Long id, ThoughtRecordCreateDTO dto) {
        requireAtLeastOne(dto);

        ThoughtRecord exist = thoughtRecordMapper.selectByUserAndId(userId, id);
        if (exist == null) {
            // 不区分「不存在」与「不是你的」：区分等于告诉对方这个 id 真实存在
            throw BizException.of(ErrorCode.NOT_FOUND, "记录不存在或已删除");
        }

        exist.setUserId(userId);
        applyFields(exist, dto);
        // 编辑时若这次没采纳 AI 建议，要把标记改回 0，
        // 否则一条「AI 建议过但被否决」的记录会永远显示成 AI 参与过
        exist.setAiSuggested(Boolean.TRUE.equals(dto.getAiSuggested()) ? 1 : 0);

        int rows = thoughtRecordMapper.update(exist);
        if (rows == 0) {
            throw BizException.of(ErrorCode.CONFLICT);
        }

        thoughtRecordMapper.deleteEmotionsByRecordId(id);
        saveEmotions(id, dto.getEmotions());

        // version 在 SQL 里被 +1，这里同步改内存值，返回给前端的才是最新版本
        exist.setVersion(exist.getVersion() + 1);
        return buildVO(exist, dto.getEmotions(), loadTagMap());
    }

    @Override
    public PageResult<ThoughtRecordVO> page(Long userId, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);

        long total = thoughtRecordMapper.countByUser(userId);
        if (total == 0) {
            return PageResult.of(List.of(), 0, safePage, safeSize);
        }

        List<ThoughtRecord> records =
                thoughtRecordMapper.selectPage(userId, (safePage - 1) * safeSize, safeSize);
        Map<Long, List<ThoughtEmotion>> emotions = loadEmotions(records);
        Map<String, DistortionTag> tags = loadTagMap();

        List<ThoughtRecordVO> items = records.stream()
                .map(r -> buildVO(r, toDtoEmotions(emotions.get(r.getId())), tags))
                .toList();

        return PageResult.of(items, total, safePage, safeSize);
    }

    @Override
    public ThoughtRecordVO detail(Long userId, Long id) {
        ThoughtRecord record = thoughtRecordMapper.selectByUserAndId(userId, id);
        if (record == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "记录不存在或已删除");
        }
        Map<Long, List<ThoughtEmotion>> emotions = loadEmotions(List.of(record));
        return buildVO(record, toDtoEmotions(emotions.get(id)), loadTagMap());
    }

    @Override
    public void delete(Long userId, Long id) {
        ThoughtRecord exist = thoughtRecordMapper.selectByUserAndId(userId, id);
        if (exist == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "记录不存在或已删除");
        }
        int rows = thoughtRecordMapper.softDelete(userId, id, exist.getVersion());
        if (rows == 0) {
            throw BizException.of(ErrorCode.CONFLICT);
        }
    }

    @Override
    public List<ThoughtRecordVO.DistortionVO> distortionLibrary() {
        return distortionTagMapper.selectAll().stream().map(this::toDistortionVO).toList();
    }

    @Override
    public ThoughtRecordVO.DistortionVO distortionDetail(String code) {
        DistortionTag tag = distortionTagMapper.selectByCode(code);
        if (tag == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "没有这个扭曲类型");
        }
        return toDistortionVO(tag);
    }

    // ------------------------------------------------------------------
    // 私有辅助
    // ------------------------------------------------------------------

    /**
     * 校验「情境或自动思维至少填一项」。
     *
     * <p>这条规则无法用 Bean Validation 表达（跨字段的「或」关系），
     * 所以放在 Service。提示文案要说清是「或」——只说「必填」会让用户
     * 以为是两个都必须填，然后去补一个他本来没有的场景描述。
     */
    private void requireAtLeastOne(ThoughtRecordCreateDTO dto) {
        boolean hasSituation = notBlank(dto.getSituation());
        boolean hasThought = notBlank(dto.getAutoThought());
        if (!hasSituation && !hasThought) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED,
                    "「发生了什么事」和「脑子里那句话」，写其中一个就能保存");
        }
    }

    /** 七栏内容落进实体。空白统一转 null，避免库里同时出现 '' 与 NULL */
    private void applyFields(ThoughtRecord record, ThoughtRecordCreateDTO dto) {
        record.setSituation(trimToNull(dto.getSituation()));
        record.setAutoThought(trimToNull(dto.getAutoThought()));
        record.setEvidenceFor(trimToNull(dto.getEvidenceFor()));
        record.setEvidenceAgainst(trimToNull(dto.getEvidenceAgainst()));
        record.setAlternative(trimToNull(dto.getAlternative()));
        record.setOutcome(trimToNull(dto.getOutcome()));
        record.setDistortionCodes(joinCodes(dto.getDistortionCodes()));
        record.setSource(normalizeSource(dto.getSource()));
        record.setOccurredAt(dto.getOccurredAt());
    }

    /**
     * 来源归一化。
     *
     * <p>认不出的值回落 USER 而不是报错：来源只用于统计
     * 「模板起步的记录是否更完整」，为一个统计维度拦住整次保存，代价大于收益。
     */
    private String normalizeSource(String raw) {
        if (raw == null || raw.isBlank()) {
            return "USER";
        }
        String s = raw.trim().toUpperCase();
        return VALID_SOURCES.contains(s) ? s : "USER";
    }

    /**
     * 校验并拼接扭曲编码。
     *
     * <p>字典里查不到的编码直接丢弃而不是报错：用户不会因为一个标签被忽略
     * 就无法保存整份记录——七栏里的文字才是他真正写下的东西。
     * 丢弃时记一条日志，便于发现版本不一致。同时去重：同一个标签点两次
     * 不应存成 {@code filter,filter}。
     */
    private String joinCodes(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        Map<String, DistortionTag> tags = loadTagMap();
        List<String> valid = new ArrayList<>();
        for (String code : codes) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String c = code.trim();
            if (!tags.containsKey(c)) {
                log.debug("忽略未知的扭曲编码 {}", c);
                continue;
            }
            if (!valid.contains(c)) {
                valid.add(c);
            }
        }
        return valid.isEmpty() ? null : String.join(",", valid);
    }

    private void saveEmotions(Long recordId, List<ThoughtRecordCreateDTO.EmotionItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<ThoughtEmotion> list = new ArrayList<>();
        for (ThoughtRecordCreateDTO.EmotionItem item : items) {
            String name = trimToNull(item.name());
            if (name == null) {
                continue;
            }
            ThoughtEmotion e = new ThoughtEmotion();
            e.setThoughtRecordId(recordId);
            e.setEmotionName(name);
            // 前强度没填时存 0 而不是 NULL：0 表示「有这种情绪但说不上多强」，
            // 与「没有这条情绪」是不同的两件事，前者仍应计入情绪分布。
            // 后强度则必须保留 NULL——「还没测」和「降到 0」不能混为一谈。
            e.setIntensity(item.intensity() == null ? 0 : item.intensity());
            e.setIntensityAfter(item.intensityAfter());
            list.add(e);
        }
        if (!list.isEmpty()) {
            thoughtRecordMapper.insertEmotions(list);
        }
    }

    /**
     * 批量取情绪条目并按 recordId 分组。
     *
     * <p>空列表必须提前返回——{@code IN ()} 是非法 SQL，
     * 而「这一页没有记录」是新用户第一次打开页面的常态。
     */
    private Map<Long, List<ThoughtEmotion>> loadEmotions(List<ThoughtRecord> records) {
        if (records.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = records.stream().map(ThoughtRecord::getId).toList();
        return thoughtRecordMapper.selectEmotionsByRecordIds(ids).stream()
                .collect(Collectors.groupingBy(ThoughtEmotion::getThoughtRecordId));
    }

    /** 字典只有 10 行，一次全取；不按 code 逐个查，那是 10 次往返 */
    private Map<String, DistortionTag> loadTagMap() {
        Map<String, DistortionTag> map = new LinkedHashMap<>();
        for (DistortionTag t : distortionTagMapper.selectAll()) {
            map.put(t.getCode(), t);
        }
        return map;
    }

    /** 把库里的情绪实体还原成 DTO 形状，让 buildVO 只有一条构造路径 */
    private List<ThoughtRecordCreateDTO.EmotionItem> toDtoEmotions(List<ThoughtEmotion> list) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        return list.stream()
                .map(e -> new ThoughtRecordCreateDTO.EmotionItem(
                        e.getEmotionName(), e.getIntensity(), e.getIntensityAfter()))
                .toList();
    }

    private ThoughtRecordVO.DistortionVO toDistortionVO(DistortionTag t) {
        ThoughtRecordVO.DistortionVO vo = new ThoughtRecordVO.DistortionVO();
        vo.setCode(t.getCode());
        vo.setName(t.getName());
        vo.setDefinition(t.getDefinition());
        vo.setExample(t.getExample());
        vo.setPractice(t.getPractice());
        vo.setQuestions(readStringList(t.getQuestions()));
        return vo;
    }

    /**
     * 解析 JSON 数组字符串。
     *
     * <p>解析失败返回 null 而不是空列表：前端据此决定「不显示这一块」，
     * 而不是显示一个标题下面空着。
     */
    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            log.warn("扭曲自查问句解析失败: {}", e.getMessage());
            return null;
        }
    }

    private ThoughtRecordVO buildVO(ThoughtRecord r,
                                    List<ThoughtRecordCreateDTO.EmotionItem> emotions,
                                    Map<String, DistortionTag> tags) {
        ThoughtRecordVO vo = new ThoughtRecordVO();
        vo.setId(r.getId());
        vo.setSituation(r.getSituation());
        vo.setAutoThought(r.getAutoThought());
        vo.setEvidenceFor(r.getEvidenceFor());
        vo.setEvidenceAgainst(r.getEvidenceAgainst());
        vo.setAlternative(r.getAlternative());
        vo.setOutcome(r.getOutcome());
        vo.setSource(r.getSource() == null ? "USER" : r.getSource());
        vo.setOccurredAt(r.getOccurredAt());
        vo.setCreatedAt(r.getCreatedAt());
        vo.setUpdatedAt(r.getUpdatedAt());
        vo.setVersion(r.getVersion());
        vo.setAiSuggested(r.getAiSuggested() != null && r.getAiSuggested() == 1);

        List<ThoughtRecordVO.EmotionVO> emotionVOs = new ArrayList<>();
        if (emotions != null) {
            for (ThoughtRecordCreateDTO.EmotionItem e : emotions) {
                ThoughtRecordVO.EmotionVO ev = new ThoughtRecordVO.EmotionVO();
                ev.setName(e.name());
                ev.setIntensity(e.intensity());
                ev.setIntensityAfter(e.intensityAfter());
                emotionVOs.add(ev);
            }
        }
        vo.setEmotions(emotionVOs);
        vo.setIntensityDrop(calcDrop(emotionVOs));

        // 编码 → 中文名。查不到的跳过（可能字典后来删了这条）
        List<ThoughtRecordVO.DistortionVO> distortions = new ArrayList<>();
        if (r.getDistortionCodes() != null && !r.getDistortionCodes().isBlank()) {
            for (String code : r.getDistortionCodes().split(",")) {
                DistortionTag t = tags.get(code.trim());
                if (t != null) {
                    distortions.add(toDistortionVO(t));
                }
            }
        }
        // 按字典顺序（sort_no）排，而不是用户勾选顺序：
        // 同一个人两次记录里的标签顺序一致，翻历史时更容易对照
        distortions.sort(Comparator.comparing(d -> {
            DistortionTag t = tags.get(d.getCode());
            return t == null || t.getSortNo() == null ? Integer.MAX_VALUE : t.getSortNo();
        }));
        vo.setDistortions(distortions);

        vo.setFilledCount(countFilled(r, emotionVOs));
        return vo;
    }

    /**
     * 算情绪强度的整体下降幅度。
     *
     * <p>只统计<b>前后都填了</b>的情绪。混进未填后强度的条目会把均值拉低，
     * 让「还没回访」看起来像「已经改善了」——那是自欺。
     * 一条都没有时返回 null，前端据此显示「还没有对比数据」，而不是「下降 0」。
     */
    private Integer calcDrop(List<ThoughtRecordVO.EmotionVO> emotions) {
        int beforeSum = 0;
        int afterSum = 0;
        int n = 0;
        for (ThoughtRecordVO.EmotionVO e : emotions) {
            if (e.getIntensity() != null && e.getIntensityAfter() != null) {
                beforeSum += e.getIntensity();
                afterSum += e.getIntensityAfter();
                n++;
            }
        }
        if (n == 0) {
            return null;
        }
        return Math.round((beforeSum - afterSum) / (float) n);
    }

    /**
     * 数已填几栏（按需求书 ①~⑦ 的口径，不含 outcome）。
     *
     * <p>情绪算一栏，只要有一条就算填了。这样「5/7」和用户在界面上
     * 看到的七个步骤一一对应，不会出现「七栏都写了却显示 6/7」的困惑。
     */
    private int countFilled(ThoughtRecord r, List<ThoughtRecordVO.EmotionVO> emotions) {
        int n = 0;
        if (notBlank(r.getSituation())) {
            n++;
        }
        if (notBlank(r.getAutoThought())) {
            n++;
        }
        if (emotions != null && !emotions.isEmpty()) {
            n++;
        }
        if (notBlank(r.getEvidenceFor())) {
            n++;
        }
        if (notBlank(r.getEvidenceAgainst())) {
            n++;
        }
        if (r.getDistortionCodes() != null && !r.getDistortionCodes().isBlank()) {
            n++;
        }
        if (notBlank(r.getAlternative())) {
            n++;
        }
        return n;
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
