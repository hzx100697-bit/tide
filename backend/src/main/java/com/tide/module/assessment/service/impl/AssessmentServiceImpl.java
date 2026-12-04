package com.tide.module.assessment.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.assessment.dto.SaveAnswersDTO;
import com.tide.module.assessment.entity.Assessment;
import com.tide.module.assessment.entity.AssessmentAnswer;
import com.tide.module.assessment.entity.AssessmentResult;
import com.tide.module.assessment.entity.ScaleDefinition;
import com.tide.module.assessment.mapper.AssessmentMapper;
import com.tide.module.assessment.scoring.ScoreResult;
import com.tide.module.assessment.scoring.ScalePaperParser;
import com.tide.module.assessment.scoring.ScoringService;
import com.tide.module.assessment.service.AssessmentService;
import com.tide.module.assessment.vo.AssessmentResultVO;
import com.tide.module.assessment.vo.AssessmentVOs;
import com.tide.module.minor.service.MinorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测评服务（FR-24 ~ FR-32）。
 *
 * <p><b>三处必须解释的设计</b>：
 * <ol>
 *   <li><b>提交要求全部作答</b>。少答一题的 SUM 型量表会得到偏低的分，
 *       而偏低的分会让用户误以为「情况还好」。与其给出一个不准的数，
 *       不如拦住并告诉他还剩几题。这是唯一一处宁可拦住也不放行的地方；</li>
 *   <li><b>结果存快照</b>。题库或计分规则以后调整时，历史记录的分级不能跟着变——
 *       「上次说轻度，这次打开变中度」对心理健康应用是致命的；</li>
 *   <li><b>解读只说含义与下一步，不说结论</b>。FR-31 禁止「你患有 XX 症」，
 *       这不靠写文案时记得，而是靠这里根本不产出那种字段。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AssessmentServiceImpl implements AssessmentService {

    private final AssessmentMapper assessmentMapper;
    private final ScoringService scoringService;
    private final ScalePaperParser paperParser;
    private final ObjectMapper objectMapper;
    private final MinorService minorService;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** FR-32：同量表 7 天内重复测评，提示间隔过短 */
    private static final int REPEAT_WARN_DAYS = 7;

    @Override
    public List<AssessmentVOs.ScaleSummaryVO> scales(String ageGroup) {
        int age = impliedAge(ageGroup);
        List<AssessmentVOs.ScaleSummaryVO> list = new ArrayList<>();
        for (ScaleDefinition s : assessmentMapper.selectEnabledScales(age)) {
            AssessmentVOs.ScaleSummaryVO vo = new AssessmentVOs.ScaleSummaryVO();
            vo.setCode(s.getCode());
            vo.setName(s.getName());
            vo.setCategory(s.getCategory());
            vo.setCategoryLabel(categoryLabel(s.getCategory()));
            vo.setDescription(s.getDescription());
            vo.setItemCount(s.getItemCount());
            vo.setEstimatedMinutes(estimateMinutes(s.getItemCount()));
            vo.setDisclaimer(s.getDisclaimer());
            list.add(vo);
        }
        return list;
    }

    @Override
    public AssessmentVOs.ScaleDetailVO scaleDetail(String code, Long userId, String ageGroup) {
        ScaleDefinition s = requireScale(code);

        AssessmentVOs.ScaleDetailVO vo = new AssessmentVOs.ScaleDetailVO();
        vo.setCode(s.getCode());
        vo.setName(s.getName());
        vo.setCategory(s.getCategory());
        vo.setCategoryLabel(categoryLabel(s.getCategory()));
        vo.setDescription(s.getDescription());
        vo.setItemCount(s.getItemCount());
        vo.setDisclaimer(s.getDisclaimer());

        ScalePaperParser.ScalePaper paper = paperParser.parse(s.getItemsJson());
        List<AssessmentVOs.QuestionVO> questions = new ArrayList<>();
        for (ScalePaperParser.Item item : paper.items()) {
            AssessmentVOs.QuestionVO q = new AssessmentVOs.QuestionVO();
            q.setNo(item.no());
            q.setText(item.text());
            List<AssessmentVOs.OptionVO> opts = new ArrayList<>();
            for (ScalePaperParser.Option o : item.options()) {
                AssessmentVOs.OptionVO ov = new AssessmentVOs.OptionVO();
                ov.setText(o.text());
                ov.setValue(o.value());
                opts.add(ov);
            }
            q.setOptions(opts);
            questions.add(q);
        }
        vo.setQuestions(questions);

        // 有未提交的草稿就把 id 带回去，前端可以提示「还有 N 题没答完」
        Assessment draft = assessmentMapper.selectLatestDraft(userId, code);
        if (draft != null) {
            vo.setDraftAssessmentId(draft.getId());
        }

        // 有未提交的草稿时带回去，前端直接续答——「中断续答」是 A.5 的明确要求
        Assessment latest = assessmentMapper.selectLatestSubmitted(userId, code);
        if (latest != null && latest.getSubmittedAt() != null) {
            long days = ChronoUnit.DAYS.between(
                    latest.getSubmittedAt().toLocalDate(), LocalDateTime.now().toLocalDate());
            vo.setDaysSinceLastSubmit(days);
            if (days < REPEAT_WARN_DAYS) {
                vo.setIntervalWarning(
                        "你 " + (days == 0 ? "今天" : days + " 天前") + "刚做过这个量表。"
                                + "间隔太短，分数变化多半反映的是当时的状态，参考意义有限。");
            }
        }
        return vo;
    }

    @Override
    @Transactional
    public AssessmentVOs.AssessmentVO start(Long userId, String scaleCode) {
        // FR-45：未成年人时段与时长限制，服务端兜底
        minorService.assertCanWrite(userId);
        ScaleDefinition s = requireScale(scaleCode);

        // A.5「支持中断续答」：先看有没有没提交的草稿。有就带着已答的题回去。
        //
        // 若这里无脑新建，用户中途关掉页面、下次点开就是一份空卷——
        // 他上次答的那些还在库里，但对不上任何 assessmentId，等于白答。
        // 这也是为什么不需要前端先问一句「我有没有草稿」：问了再开始，
        // 两次请求之间仍可能生成新草稿，复用同一条路径才没有竞态。
        Assessment draft = assessmentMapper.selectLatestDraft(userId, s.getCode());
        if (draft != null) {
            Map<Integer, Integer> saved = new LinkedHashMap<>();
            for (AssessmentAnswer ans : assessmentMapper.selectAnswers(draft.getId())) {
                saved.put(ans.getItemNo(), ans.getAnswerValue());
            }
            log.debug("复用草稿 assessmentId={} 已答 {} 题", draft.getId(), saved.size());
            return toAssessmentVO(draft, s, saved);
        }

        Assessment a = new Assessment();
        a.setUserId(userId);
        a.setScaleCode(s.getCode());
        a.setStatus("DRAFT");
        a.setStartedAt(LocalDateTime.now());
        assessmentMapper.insertAssessment(a);

        return toAssessmentVO(a, s, Map.of());
    }

    @Override
    @Transactional
    public AssessmentVOs.AssessmentVO saveAnswers(Long userId, Long id, SaveAnswersDTO dto) {
        Assessment a = requireOwnAssessment(userId, id);
        if ("SUBMITTED".equals(a.getStatus())) {
            throw BizException.of(ErrorCode.CONFLICT, "这次测评已经提交过了，不能再改答案");
        }
        ScaleDefinition s = requireScale(a.getScaleCode());
        ScalePaperParser.ScalePaper paper = paperParser.parse(s.getItemsJson());

        List<AssessmentAnswer> rows = new ArrayList<>();
        Map<Integer, Integer> saved = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> entry : dto.getAnswers().entrySet()) {
            Integer itemNo = entry.getKey();
            Integer index = entry.getValue();
            if (itemNo == null || index == null) {
                continue;
            }
            ScalePaperParser.Item question = paper.byNo(itemNo);
            if (question == null) {
                // 题号不存在：可能前端缓存了旧题库。丢弃而不是报错，
                // 否则用户会卡在「怎么都存不上」的状态里
                log.debug("忽略不存在的题号 {}（量表 {}）", itemNo, s.getCode());
                continue;
            }
            // 作答值是「选项下标」，必须落在该题选项范围内。
            // 超范围说明请求有问题，直接存进去会让计分算出离谱的分数
            if (index < 0 || index >= question.options().size()) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED,
                        "第 " + itemNo + " 题的作答不合法");
            }
            AssessmentAnswer row = new AssessmentAnswer();
            row.setAssessmentId(id);
            row.setItemNo(itemNo);
            // DIMENSION 型存选项下标，其余存选项配置的 value。
            // 两者都由题目的 options 决定，这里统一取配置值最稳妥——
            // MBTI 的选项没有 value，解析器已按下标兜底
            ScalePaperParser.Option opt = question.options().get(index);
            int stored = opt.value() == null ? index : opt.value();
            row.setAnswerValue(stored);
            rows.add(row);
            saved.put(itemNo, stored);
        }

        if (!rows.isEmpty()) {
            assessmentMapper.upsertAnswers(rows);
        }
        return toAssessmentVO(a, s, saved);
    }

    @Override
    @Transactional
    public AssessmentResultVO submit(Long userId, Long id, String ageGroup) {
        Assessment a = requireOwnAssessment(userId, id);
        if ("SUBMITTED".equals(a.getStatus())) {
            throw BizException.of(ErrorCode.CONFLICT, "这次测评已经提交过了");
        }
        ScaleDefinition s = requireScale(a.getScaleCode());
        ScalePaperParser.ScalePaper paper = paperParser.parse(s.getItemsJson());

        List<AssessmentAnswer> answers = assessmentMapper.selectAnswers(id);
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (AssessmentAnswer ans : answers) {
            map.put(ans.getItemNo(), ans.getAnswerValue());
        }

        // 必须全部作答：少答一题会让 SUM 型量表算出偏低的分，
        // 而偏低的分会让用户误以为「情况还好」——这比拦住他更糟
        List<Integer> missing = new ArrayList<>();
        for (ScalePaperParser.Item item : paper.items()) {
            if (!map.containsKey(item.no())) {
                missing.add(item.no());
            }
        }
        if (!missing.isEmpty()) {
            String list = missing.size() > 5
                    ? missing.subList(0, 5).toString() + " 等"
                    : missing.toString();
            throw BizException.of(ErrorCode.VALIDATION_FAILED,
                    "还有 " + missing.size() + " 题没答（第 " + list + " 题）。"
                            + "答完才能算分——少答会让分数偏低，反而不准");
        }

        ScoreResult sr = scoringService.score(s, map);
        String detailJson = writeJson(sr.detail());

        AssessmentResult r = new AssessmentResult();
        r.setAssessmentId(id);
        r.setUserId(userId);
        r.setScaleCode(s.getCode());
        r.setTotalScore(sr.totalScore());
        r.setLevelCode(sr.levelCode());
        r.setLevelLabel(sr.levelLabel());
        r.setDetailJson(detailJson);
        r.setRiskFlag(sr.riskFlag());
        assessmentMapper.insertResult(r);

        assessmentMapper.updateStatus(userId, id, "SUBMITTED", LocalDateTime.now());
        a.setStatus("SUBMITTED");
        a.setSubmittedAt(LocalDateTime.now());

        return buildResultVO(userId, r, s, ageGroup, true);
    }

    @Override
    public AssessmentResultVO result(Long userId, Long id, String ageGroup) {
        AssessmentResult r = assessmentMapper.selectResultByAssessment(userId, id);
        if (r == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "这次测评还没有结果（可能尚未提交）");
        }
        ScaleDefinition s = requireScale(r.getScaleCode());
        return buildResultVO(userId, r, s, ageGroup, true);
    }

    @Override
    public List<AssessmentResultVO> history(Long userId, String scaleCode, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        List<String> codes;
        if (scaleCode != null && !scaleCode.isBlank()) {
            codes = List.of(scaleCode.trim());
        } else {
            codes = assessmentMapper.selectDistinctScaleCodes(userId);
        }

        List<AssessmentResultVO> list = new ArrayList<>();
        for (String code : codes) {
            ScaleDefinition s = assessmentMapper.selectScaleByCode(code);
            if (s == null) {
                continue;
            }
            for (AssessmentResult r : assessmentMapper.selectHistory(userId, code, safeLimit)) {
                // 历史列表不重复算相邻差值，避免 N 次额外查询；对比放在详情与趋势里
                list.add(buildResultVO(userId, r, s, "25_PLUS", false));
            }
        }
        // 按时间倒序，最近的在前
        list.sort((x, y) -> {
            String a = x.getCreatedAt() == null ? "" : x.getCreatedAt();
            String b = y.getCreatedAt() == null ? "" : y.getCreatedAt();
            return b.compareTo(a);
        });
        return list.size() > safeLimit ? list.subList(0, safeLimit) : list;
    }

    @Override
    public List<Map<String, Object>> trend(Long userId, String scaleCode, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 90);
        ScaleDefinition s = requireScale(scaleCode);
        List<AssessmentResult> rows = assessmentMapper.selectHistory(userId, scaleCode, safeLimit);

        List<Map<String, Object>> points = new ArrayList<>();
        for (AssessmentResult r : rows) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("assessmentId", r.getAssessmentId());
            p.put("date", r.getCreatedAt() == null ? null : r.getCreatedAt().toLocalDate().format(DATE));
            p.put("score", r.getTotalScore());
            p.put("levelCode", r.getLevelCode());
            p.put("levelLabel", r.getLevelLabel());
            points.add(p);
        }
        // 查询是倒序（最近在前），图表要正序
        Collections.reverse(points);
        return points;
    }

    // ------------------------------------------------------------------
    // 私有辅助
    // ------------------------------------------------------------------

    private ScaleDefinition requireScale(String code) {
        ScaleDefinition s = assessmentMapper.selectScaleByCode(code);
        if (s == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "没有这个量表");
        }
        return s;
    }

    private Assessment requireOwnAssessment(Long userId, Long id) {
        Assessment a = assessmentMapper.selectAssessment(userId, id);
        if (a == null) {
            // 不区分「不存在」与「不是你的」，避免探测 id
            throw BizException.of(ErrorCode.NOT_FOUND, "测评不存在");
        }
        return a;
    }

    private AssessmentVOs.AssessmentVO toAssessmentVO(Assessment a, ScaleDefinition s,
                                                      Map<Integer, Integer> answers) {
        AssessmentVOs.AssessmentVO vo = new AssessmentVOs.AssessmentVO();
        vo.setId(a.getId());
        vo.setScaleCode(a.getScaleCode());
        vo.setScaleName(s.getName());
        vo.setStatus(a.getStatus());
        vo.setItemCount(s.getItemCount());
        vo.setAnswers(toIndexMap(s, answers));
        vo.setAnsweredCount(answers.size());
        vo.setStartedAt(a.getStartedAt() == null ? null : a.getStartedAt().toString());
        vo.setSubmittedAt(a.getSubmittedAt() == null ? null : a.getSubmittedAt().toString());
        return vo;
    }

    /**
     * 把库里存的「选项取值」翻译成「选项下标」再回给前端。
     *
     * <p><b>为什么需要这层翻译</b>：{@code assessment_answer.answer_value} 存的是
     * 选项配置里的 {@code value}（选项没有 value 时退化为下标）。对 PHQ-9 这种
     * 0~3 的 Likert 量表，value 和下标刚好相同，看不出区别；但 PSQI 的选项
     * value 是 1~4 —— 把 4 当下标还给前端，答题页会找不到第 5 个选项，
     * 那道题就显示成「没答」，用户以为进度丢了，重新点一次又存成另一个值。
     *
     * <p>库里存 value 而不是下标，是因为 value 是量表自己的刻度（PSQI 的
     * 「1 点后」就该是 4 分），统计和导出时不用回头查题库；而下标是渲染概念，
     * 只在答题页有意义。两者在接口层转换，比让两端各自猜要稳。
     */
    private Map<Integer, Integer> toIndexMap(ScaleDefinition s, Map<Integer, Integer> stored) {
        if (stored == null || stored.isEmpty()) {
            return Map.of();
        }
        ScalePaperParser.ScalePaper paper = paperParser.parse(s.getItemsJson());
        Map<Integer, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> e : stored.entrySet()) {
            ScalePaperParser.Item item = paper.byNo(e.getKey());
            if (item == null) {
                // 题库改过、这题已被删：原样带回，至少不丢信息
                out.put(e.getKey(), e.getValue());
                continue;
            }
            int index = 0;
            for (int i = 0; i < item.options().size(); i++) {
                Integer v = item.options().get(i).value();
                int actual = v == null ? i : v;
                if (actual == e.getValue()) {
                    index = i;
                    break;
                }
            }
            out.put(e.getKey(), index);
        }
        return out;
    }

    /**
     * 组装结果 VO，并按 FR-31 生成解读。
     *
     * @param withCompare 是否查上一次的结果做对比。历史列表里关掉，避免 N 次查询
     */
    private AssessmentResultVO buildResultVO(Long userId, AssessmentResult r, ScaleDefinition s,
                                             String ageGroup, boolean withCompare) {
        AssessmentResultVO vo = new AssessmentResultVO();
        vo.setAssessmentId(r.getAssessmentId());
        vo.setScaleCode(r.getScaleCode());
        vo.setScaleName(s.getName());
        vo.setCategory(s.getCategory());
        vo.setCategoryLabel(categoryLabel(s.getCategory()));
        vo.setTotalScore(r.getTotalScore());
        vo.setLevelCode(r.getLevelCode());
        vo.setLevelLabel(r.getLevelLabel());
        vo.setRiskFlag(r.getRiskFlag() != null && r.getRiskFlag() == 1);
        vo.setDetail(readDetail(r.getDetailJson()));
        vo.setDisclaimer(s.getDisclaimer());
        vo.setCreatedAt(r.getCreatedAt() == null ? null : r.getCreatedAt().toString());

        // ---- FR-31 解读的四段：含义 / 分级说明 / 局限 / 下一步 ----
        vo.setMeaning(meaningOf(s, r));
        vo.setLevelExplanation(levelExplanationOf(s, r));
        vo.setLimitation(limitationOf(s));
        vo.setNextActions(nextActionsOf(s, r));

        // 未成年人额外提示
        if (isMinor(ageGroup)) {
            vo.setMinorNotice("如果你愿意，可以把结果告诉家长或任何一个你信任的成年人。"
                    + "一个人扛着这些感受会很累。");
        }

        // 与上一次对比（FR-32 的「相邻两次对比」）
        if (withCompare) {
            List<AssessmentResult> history =
                    assessmentMapper.selectHistory(userId, r.getScaleCode(), 5);
            for (AssessmentResult prev : history) {
                if (!prev.getAssessmentId().equals(r.getAssessmentId())
                        && prev.getCreatedAt() != null && r.getCreatedAt() != null
                        && prev.getCreatedAt().isBefore(r.getCreatedAt())) {
                    vo.setPreviousScore(prev.getTotalScore());
                    vo.setScoreDelta(r.getTotalScore() - prev.getTotalScore());
                    break;
                }
            }
        }
        return vo;
    }

    /** 得分含义：说清这个数是怎么来的，不说它代表什么病 */
    private String meaningOf(ScaleDefinition s, AssessmentResult r) {
        if ("MENTAL".equals(s.getCategory())) {
            if ("PSQI".equals(s.getCode())) {
                return "总分 " + r.getTotalScore() + " 分（0~21 分）。"
                        + "分数越高表示睡眠问题越明显，7 分是常用的参考界线。";
            }
            return "总分 " + r.getTotalScore() + " 分。"
                    + "分数越高，表示最近两周这类困扰出现得越频繁。";
        }
        if ("PERSONALITY".equals(s.getCategory())) {
            return "结果类型：" + r.getLevelCode() + "。"
                    + "这是按你的作答倾向算出来的，不代表能力强弱。";
        }
        return "三码：" + r.getLevelCode() + "。"
                + "这是按你对各类活动的兴趣程度排序得出的。";
    }

    /**
     * 分级说明。
     *
     * <p>刻意不用「轻度抑郁」「中度焦虑」这类说法，改用
     * 「处在较低的区间」「值得进一步评估」——
     * 同一个分数，换个说法对用户的影响完全不同。
     */
    private String levelExplanationOf(ScaleDefinition s, AssessmentResult r) {
        if (!"MENTAL".equals(s.getCategory())) {
            return "这份结果更适合拿来对照自己的倾向，而不是用来定义自己。"
                    + "人在不同阶段会有不同答案，过一段时间再做，结果可能不一样。";
        }
        return switch (r.getLevelCode()) {
            case "NONE" -> "这个分数处在很低的区间，说明最近这类困扰很少出现。";
            case "MILD" -> "这个分数处在轻度区间。它提示有些困扰存在，但还不到需要特别处理的程度。";
            case "MODERATE" -> "这个分数处在中等区间，值得留意。它不是诊断，但说明最近这段时间不太轻松。";
            case "MOD_SEVERE" -> "这个分数处在偏高的区间。建议找个时间与专业人士聊一聊，越早越省力。";
            case "SEVERE" -> "这个分数处在较高的区间。这不等于你有某种病，但它是一个明确的信号：该找人帮忙了。";
            case "GOOD" -> "各成分合计在参考界线以内。";
            case "POOR" -> "各成分合计超过了常用参考界线，说明睡眠质量值得关注。";
            default -> "分级：" + r.getLevelLabel() + "。";
        };
    }

    /** 局限性：每个量表都必须说清自己测不准的地方 */
    private String limitationOf(ScaleDefinition s) {
        return switch (s.getCategory()) {
            case "MENTAL" -> "这类量表是筛查工具，不是诊断依据。分数会受最近睡眠、身体状况、"
                    + "甚至答题时心情的影响；同样的状态，隔一周再测可能差好几分。"
                    + "确诊需要临床访谈，任何在线量表都替代不了。";
            case "PERSONALITY" -> "人格类量表的结果受题目措辞与自评状态影响较大，"
                    + "不同版本可能给出不同类型。它适合用来自我观察，不适合用来给自己或别人下定义。";
            default -> "职业兴趣会随经历变化，一次结果不代表你只能做某类工作。"
                    + "把它当作「目前更愿意投入什么」的参考，而不是限制。";
        };
    }

    /** 下一步：给可执行的，不给「保持乐观」这种没法做的建议 */
    private List<String> nextActionsOf(ScaleDefinition s, AssessmentResult r) {
        List<String> list = new ArrayList<>();

        if ("MENTAL".equals(s.getCategory())) {
            if (r.getRiskFlag() != null && r.getRiskFlag() == 1) {
                // 风险项优先，且必须排在最前面：不能被后面的通用建议稀释
                list.add("你提到了伤害自己的念头。请现在就联系 400-161-9995（24 小时心理援助热线），"
                        + "或告诉身边任何一个你能联系到的人。");
            }
            switch (r.getLevelCode()) {
                case "NONE", "MILD" -> {
                    list.add("继续记录心情，两周后再测一次，看是不是在变化。");
                    list.add("可以做一次七栏思维记录，把最近反复出现的一个念头拆开看看。");
                }
                case "MODERATE" -> {
                    list.add("先去 CBT 练习里做一次思维记录，或试试行为激活，从难度最低的开始。");
                    list.add("如果两周后分数没降，建议找学校心理中心或医院心理科聊一次。");
                }
                case "MOD_SEVERE", "SEVERE" -> {
                    list.add("建议尽快预约专业评估（医院心理科 / 精神卫生中心 / 学校心理中心）。");
                    list.add("在此之前，先把安全计划里的求助电话填好，并告诉一个身边的人你最近的状况。");
                }
                case "POOR" -> {
                    list.add("先记录一周睡眠日志，看看是入睡难、易醒，还是睡不够。");
                    list.add("连续两周睡眠效率低于 85% 时，建议咨询专业医生。");
                }
                default -> list.add("两周后再测一次，观察变化。");
            }
        } else if ("PERSONALITY".equals(s.getCategory())) {
            list.add("看看结果里分数最低的那个维度——那通常是你较少使用、但在某些场合需要的方式。");
            list.add("过半年再做一次，对比两次的差异，比单次结果更有信息量。");
        } else {
            list.add("把三码对应到具体岗位去看，而不是只看类型名称。");
            list.add("找 2~3 个正在做这类工作的人聊一次，比测评更能校准预期。");
        }
        return list;
    }

    private String categoryLabel(String category) {
        return switch (category == null ? "" : category) {
            case "MENTAL" -> "心理健康";
            case "PERSONALITY" -> "人格";
            case "CAREER" -> "职业";
            default -> "其他";
        };
    }

    /** 估算用时：约 4 秒一题，向上取整到分钟。给用户一个心理预期，别让他以为要点很久 */
    private int estimateMinutes(Integer itemCount) {
        int n = itemCount == null ? 0 : itemCount;
        return Math.max(1, (n * 4 + 59) / 60);
    }

    /** 年龄分组 → 隐含年龄。量表只配了 age_min 门槛，用区间下沿代表即可 */
    private int impliedAge(String ageGroup) {
        return switch (ageGroup == null ? "" : ageGroup) {
            case "UNDER14" -> 12;
            case "14_17" -> 15;
            case "18_24" -> 20;
            case "25_PLUS" -> 30;
            // 未填年龄时按成年处理：拦住成年人比放行未成年人代价更大，
            // 而未成年人保护另有 FR-31 的结果页提示兜底
            default -> 18;
        };
    }

    private boolean isMinor(String ageGroup) {
        return "UNDER14".equals(ageGroup) || "14_17".equals(ageGroup);
    }

    private String writeJson(Map<String, Object> detail) {
        try {
            return objectMapper.writeValueAsString(detail);
        } catch (Exception e) {
            log.warn("结果明细序列化失败，仅保存总分: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, Object> readDetail(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.warn("结果明细解析失败: {}", e.getMessage());
            return Map.of();
        }
    }
}
