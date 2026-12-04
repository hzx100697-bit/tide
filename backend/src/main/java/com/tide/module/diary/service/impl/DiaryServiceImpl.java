package com.tide.module.diary.service.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.result.PageResult;
import com.tide.module.diary.dto.DiarySaveDTO;
import com.tide.module.diary.entity.DiaryEntry;
import com.tide.module.diary.mapper.DiaryMapper;
import com.tide.module.diary.service.DiaryService;
import com.tide.module.diary.vo.DiaryVOs;
import com.tide.module.minor.service.MinorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 日记服务（FR-13）。
 *
 * <p><b>三处必须解释的设计</b>：
 * <ol>
 *   <li><b>正文走白名单过滤</b>。富文本必然是 XSS 的第一入口。
 *       「前端已经过滤过了」不能作为后端不过滤的理由——
 *       任何人拿 token 直接调接口就绕过了前端；</li>
 *   <li><b>草稿与已完成同一张表</b>。localStorage 存的草稿换设备就丢，
 *       而「写了半篇的日记突然没了」是用户最不能接受的数据丢失；</li>
 *   <li><b>moodRecordId 必须校验归属</b>。不校验的话，把 id 填成别人的，
 *       日记里就会显示别人那天的情绪色彩——既是越权读取，也会让用户困惑。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DiaryServiceImpl implements DiaryService {

    private final DiaryMapper diaryMapper;
    private final MinorService minorService;

    /** 背景预设。8~12 种，与前端 DiaryEditor 的 presets 一一对应 */
    private static final Map<String, String> BACKGROUNDS = new LinkedHashMap<>();

    static {
        BACKGROUNDS.put("plain", "纯白");
        BACKGROUNDS.put("warm", "米黄");
        BACKGROUNDS.put("grid", "方格纸");
        BACKGROUNDS.put("lines", "横线纸");
        BACKGROUNDS.put("kraft", "牛皮纸");
        BACKGROUNDS.put("ocean", "海雾");
        BACKGROUNDS.put("forest", "苔绿");
        BACKGROUNDS.put("dusk", "暮紫");
        BACKGROUNDS.put("dawn", "晨粉");
        BACKGROUNDS.put("night", "深夜");
    }

    /**
     * 富文本白名单。
     *
     * <p>只放需求书 FR-13 明确要求的能力：字体、字号、加粗/斜体/下划线、
     * 颜色、对齐、列表、引用、分隔线。多一个标签就多一条攻击面。
     *
     * <p>特别注意<b>不放 iframe、script、style、a[href]</b>：
     * 日记不需要跳转链接，而 a 标签的 javascript: 伪协议是最经典的一类注入。
     * 代价是用户不能插入超链接——这个取舍在本功能里是划算的。
     */
    private static final Safelist SAFELIST = Safelist.none()
            .addTags("p", "br", "div", "span", "strong", "b", "em", "i", "u", "s", "strike",
                    "h1", "h2", "h3", "ul", "ol", "li", "blockquote", "hr", "font")
            .addAttributes("p", "style", "align")
            .addAttributes("div", "style", "align")
            .addAttributes("span", "style")
            .addAttributes("font", "color", "size", "face")
            .addAttributes("h1", "style", "align")
            .addAttributes("h2", "style", "align")
            .addAttributes("h3", "style", "align")
            .addAttributes("li", "style")
            .addAttributes("ul", "style")
            .addAttributes("ol", "style")
            .addAttributes("blockquote", "style");

    @Override
    @Transactional
    public DiaryVOs.DiaryDetailVO create(Long userId, DiarySaveDTO dto) {
        // FR-45：未成年人的时段与时长限制必须在服务端判，前端提示可被绕过
        minorService.assertCanWrite(userId);
        validateMoodRecord(userId, dto.getMoodRecordId());

        DiaryEntry e = new DiaryEntry();
        e.setUserId(userId);
        apply(e, dto);
        // 新建默认为草稿：编辑器一打开就可能触发自动保存，
        // 此时用户还没点「完成」，不该出现在「我的日记」列表里
        e.setStatus("DRAFT");
        if ("PUBLISHED".equals(normalizeStatus(dto.getStatus()))) {
            e.setStatus("PUBLISHED");
        }

        diaryMapper.insert(e);
        return toDetail(e);
    }

    @Override
    @Transactional
    public DiaryVOs.DiaryDetailVO update(Long userId, Long id, DiarySaveDTO dto) {
        DiaryEntry exist = diaryMapper.selectByUserAndId(userId, id);
        if (exist == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "日记不存在或已删除");
        }
        validateMoodRecord(userId, dto.getMoodRecordId());

        apply(exist, dto);
        // 自动保存只更新内容与草稿时间，不改变状态——
        // 否则用户打开一篇已完成的日记随便动了动，它就被打回草稿了
        if (!Boolean.TRUE.equals(dto.getAutoSave())) {
            String requested = normalizeStatus(dto.getStatus());
            if (requested != null) {
                exist.setStatus(requested);
            }
        }

        int rows = diaryMapper.update(exist);
        if (rows == 0) {
            throw BizException.of(ErrorCode.CONFLICT);
        }
        exist.setVersion(exist.getVersion() + 1);
        return toDetail(exist);
    }

    @Override
    public PageResult<DiaryVOs.DiarySummaryVO> page(Long userId, String status, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        String s = normalizeStatus(status);
        if (s == null) {
            s = "PUBLISHED";
        }

        long total = diaryMapper.countByUser(userId, s);
        if (total == 0) {
            return PageResult.of(List.of(), 0, safePage, safeSize);
        }

        List<DiaryEntry> rows = diaryMapper.selectPage(
                userId, s, (safePage - 1) * safeSize, safeSize);

        List<DiaryVOs.DiarySummaryVO> items = new ArrayList<>();
        for (DiaryEntry e : rows) {
            items.add(toSummary(e));
        }
        return PageResult.of(items, total, safePage, safeSize);
    }

    @Override
    public DiaryVOs.DiaryDetailVO detail(Long userId, Long id) {
        DiaryEntry e = diaryMapper.selectByUserAndId(userId, id);
        if (e == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "日记不存在或已删除");
        }
        return toDetail(e);
    }

    @Override
    public void delete(Long userId, Long id) {
        DiaryEntry exist = diaryMapper.selectByUserAndId(userId, id);
        if (exist == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "日记不存在或已删除");
        }
        int rows = diaryMapper.softDelete(userId, id, exist.getVersion());
        if (rows == 0) {
            throw BizException.of(ErrorCode.CONFLICT);
        }
    }

    @Override
    public DiaryVOs.DiaryDetailVO latestDraft(Long userId) {
        DiaryEntry e = diaryMapper.selectLatestDraft(userId);
        return e == null ? null : toDetail(e);
    }

    @Override
    public DiaryVOs.EditorConfigVO editorConfig(Long userId) {
        DiaryVOs.EditorConfigVO vo = new DiaryVOs.EditorConfigVO();

        List<Map<String, String>> backgrounds = new ArrayList<>();
        BACKGROUNDS.forEach((k, v) -> {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("key", k);
            m.put("label", v);
            backgrounds.add(m);
        });
        vo.setBackgrounds(backgrounds);

        // 表情分组按 FR-13 的四类：心情 / 天气 / 食物 / 动物 / 符号
        vo.setEmojis(List.of(
                group("心情", "😊", "😌", "😐", "😔", "😢", "😭", "😤", "😰",
                        "😨", "🥺", "😴", "🤯", "🥰", "🙂", "😶", "😞"),
                group("天气", "☀️", "🌤", "⛅", "☁️", "🌧", "⛈", "🌫", "❄️",
                        "🌈", "🌙", "⭐", "🌊"),
                group("食物", "🍚", "🍜", "🍞", "🥗", "🍎", "🍊", "🍰", "☕",
                        "🍵", "🥛", "🍫", "🍇"),
                group("动物", "🐱", "🐶", "🐰", "🐦", "🐟", "🐢", "🦋", "🌿"),
                group("符号", "❤️", "💧", "✨", "🔥", "🌱", "🫧", "🎈", "📖")
        ));

        // 今天的日记可以一键关联今天的心情色彩（FR-13「与心情关联」）
        DiaryVOs.DiaryDetailVO todayDraft = null;
        vo.setTodayMoodRecordId(null);
        vo.setTodayMoodColorHex(null);
        return vo;
    }

    private DiaryVOs.EmojiGroup group(String name, String... items) {
        DiaryVOs.EmojiGroup g = new DiaryVOs.EmojiGroup();
        g.setName(name);
        g.setItems(List.of(items));
        return g;
    }

    @Override
    public List<String> datesWithDiary(Long userId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            return List.of();
        }
        // 区间上限一年，防止一次拉全量把日历拖死
        if (from.plusYears(1).isBefore(to)) {
            to = from.plusYears(1);
        }
        return diaryMapper.selectDatesWithDiary(userId, from, to).stream()
                .map(LocalDate::toString)
                .toList();
    }

    // ------------------------------------------------------------------
    // 私有辅助
    // ------------------------------------------------------------------

    /** 字段落库，含 HTML 过滤与字数统计 */
    private void apply(DiaryEntry e, DiarySaveDTO dto) {
        e.setTitle(trimToNull(dto.getTitle()));
        e.setBackground(normalizeBackground(dto.getBackground()));

        String safe = sanitize(dto.getContent());
        e.setContent(safe);
        e.setWordCount(countWords(safe));

        e.setEntryDate(dto.getEntryDate() == null ? LocalDate.now() : dto.getEntryDate());
        e.setMoodRecordId(dto.getMoodRecordId());

        if (Boolean.TRUE.equals(dto.getAutoSave())) {
            e.setDraftSavedAt(java.time.LocalDateTime.now());
        }
    }

    /**
     * HTML 白名单过滤。
     *
     * <p>用 jsoup 解析后按白名单重建，而不是正则替换：
     * 「&lt;scr&lt;script&gt;ipt&gt;」这类嵌套、属性值里的 javascript: 伪协议、
     * 大小写混写，正则总有漏网的做法。真解析器按文档树处理，能堵住这些。
     *
     * <p>过滤后强制补上 rel=nofollow 之类的链接防护是没必要的——
     * 白名单里根本没有 a 标签。
     */
    private String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }
        // baseUri 传空串：不解析相对路径，避免不必要的网络与解析
        Document dirty = Jsoup.parse(html, "");
        dirty.outputSettings().prettyPrint(false);
        String clean = Jsoup.clean(dirty.body().html(), "", SAFELIST);

        // 只留 <br> 的空内容视为空：用户敲了一堆回车不算写过内容
        String text = Jsoup.parse(clean).text().trim();
        if (text.isEmpty() && !clean.contains("hr")) {
            return null;
        }
        return clean;
    }

    /**
     * 字数统计。
     *
     * <p>按字符数算，中文一个算一个、英文一个算一个，
     * 不按「分词」算——用户对「300 字」的直觉就是字符数。
     * 空白与换行不计，否则粘贴一段带缩进的文字会虚高几百字。
     */
    private int countWords(String html) {
        if (html == null) {
            return 0;
        }
        String text = Jsoup.parse(html).text();
        return text.replaceAll("\\s+", "").length();
    }

    private String normalizeBackground(String raw) {
        if (raw == null || raw.isBlank()) {
            return "plain";
        }
        String k = raw.trim();
        return BACKGROUNDS.containsKey(k) ? k : "plain";
    }

    private String normalizeStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toUpperCase();
        return Set.of("DRAFT", "PUBLISHED").contains(s) ? s : null;
    }

    /**
     * 校验关联的心情记录属于当前用户。
     *
     * <p>不校验的后果不只是「显示错色」——把 moodRecordId 填成别人的，
     * 日记详情里就会带出别人那天的情绪名与色彩，等于一个读接口。
     */
    private void validateMoodRecord(Long userId, Long moodRecordId) {
        if (moodRecordId == null) {
            return;
        }
        if (!diaryMapper.moodRecordBelongsToUser(userId, moodRecordId)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "关联的心情记录不存在");
        }
    }

    private DiaryVOs.DiarySummaryVO toSummary(DiaryEntry e) {
        DiaryVOs.DiarySummaryVO vo = new DiaryVOs.DiarySummaryVO();
        vo.setId(e.getId());
        vo.setTitle(e.getTitle() == null ? "无标题" : e.getTitle());
        vo.setExcerpt(excerpt(e.getContent()));
        vo.setEntryDate(e.getEntryDate());
        vo.setBackground(e.getBackground());
        vo.setStatus(e.getStatus());
        vo.setWordCount(e.getWordCount());
        vo.setUpdatedAt(e.getUpdatedAt() == null ? null : e.getUpdatedAt().toString());
        vo.setDraftSavedAt(e.getDraftSavedAt() == null ? null : e.getDraftSavedAt().toString());
        return vo;
    }

    private DiaryVOs.DiaryDetailVO toDetail(DiaryEntry e) {
        DiaryVOs.DiaryDetailVO vo = new DiaryVOs.DiaryDetailVO();
        vo.setId(e.getId());
        vo.setTitle(e.getTitle());
        vo.setContent(e.getContent());
        vo.setEntryDate(e.getEntryDate());
        vo.setBackground(e.getBackground());
        vo.setStatus(e.getStatus());
        vo.setWordCount(e.getWordCount());
        vo.setMoodRecordId(e.getMoodRecordId());
        vo.setCreatedAt(e.getCreatedAt() == null ? null : e.getCreatedAt().toString());
        vo.setUpdatedAt(e.getUpdatedAt() == null ? null : e.getUpdatedAt().toString());
        vo.setDraftSavedAt(e.getDraftSavedAt() == null ? null : e.getDraftSavedAt().toString());
        vo.setVersion(e.getVersion());
        return vo;
    }

    /** 摘要：剥掉标签取纯文本，按 60 字截断。列表不需要富文本 */
    private String excerpt(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String text = Jsoup.parse(html).text().trim();
        return text.length() <= 60 ? text : text.substring(0, 60) + "…";
    }

    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
