package com.tide.module.exercise.selfindex;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自助索引（FR-69，ADR-05）。
 *
 * <p><b>这是本项目最重要的设计底线</b>：基础查询（我这是什么情绪、这算哪种扭曲、
 * 我现在能做什么）由本地索引覆盖，<b>不调模型、不计配额、断网可用</b>。
 * AI 留给真正需要来回对话的场景。
 *
 * <p>检索为纯内存倒排，数据在【启动期】一次性装载，运行期零 IO、零网络。
 * 性能要求 &lt; 50ms（AC-38）。
 */
@Slf4j
@Service
public class SelfIndexService {

    @Value("${tide.self-index.enabled:true}")
    private boolean enabled;

    /** 三块索引，启动期装载后只读 */
    private final Map<String, SelfIndexItem> byCode = new LinkedHashMap<>();

    @PostConstruct
    public void load() {
        loadEmotions();
        loadDistortions();
        loadPractices();
        log.info("自助索引装载完成，共 {} 条（不调模型、不计配额）", byCode.size());
    }

    /**
     * 检索。命中返回候选，未命中返回空列表——
     * 空列表是合法结果，前端据此直接进入记录流程，不阻塞。
     */
    public List<SelfIndexItem> search(String keyword, String kind, int limit) {
        if (!enabled || keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String q = keyword.trim().toLowerCase();
        List<SelfIndexItem> hits = new ArrayList<>();
        for (SelfIndexItem item : byCode.values()) {
            if (kind != null && !kind.isBlank() && !kind.equals(item.getKind())) {
                continue;
            }
            if (matches(item, q)) {
                hits.add(item);
                if (hits.size() >= limit) {
                    break;
                }
            }
        }
        return hits;
    }

    public List<SelfIndexItem> byKind(String kind) {
        List<SelfIndexItem> list = new ArrayList<>();
        for (SelfIndexItem item : byCode.values()) {
            if (item.getKind().equals(kind)) {
                list.add(item);
            }
        }
        return list;
    }

    public SelfIndexItem get(String code) {
        return byCode.get(code);
    }

    public int size() {
        return byCode.size();
    }

    private boolean matches(SelfIndexItem item, String q) {
        if (item.getTitle() != null && item.getTitle().toLowerCase().contains(q)) {
            return true;
        }
        if (item.getSummary() != null && item.getSummary().toLowerCase().contains(q)) {
            return true;
        }
        if (item.getClue() != null && item.getClue().toLowerCase().contains(q)) {
            return true;
        }
        if (item.getAliases() != null) {
            for (String a : item.getAliases()) {
                if (a.toLowerCase().contains(q)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void add(SelfIndexItem i) {
        byCode.put(i.getCode(), i);
    }

    private SelfIndexItem item(String kind, String code, String title, String summary,
                               String clue, String microAction, String... aliases) {
        SelfIndexItem i = new SelfIndexItem();
        i.setKind(kind);
        i.setCode(code);
        i.setTitle(title);
        i.setSummary(summary);
        i.setClue(clue);
        i.setMicroAction(microAction);
        i.setAliases(List.of(aliases));
        return i;
    }

    // ---------------- 第一块：情绪词索引 ----------------

    private void loadEmotions() {
        String k = "EMOTION";
        add(item(k, "emo_anxiety", "焦虑",
                "对尚未发生的事持续担心，身体处于备战状态",
                "常伴心跳快、手心出汗、坐不住、反复预演坏结果",
                "4-7-8 呼吸 3 轮，把注意力放回呼气", "紧张", "担心", "心慌", "jl", "jx"));
        add(item(k, "emo_low", "低落",
                "情绪基调下沉，对原本有兴趣的事提不起劲",
                "常伴早醒、食欲变化、动作变慢、觉得没意义",
                "写下今天最小的一件事并完成它（行为激活）", "难过", "抑郁", "没劲", "dl", "ng"));
        add(item(k, "emo_anger", "愤怒",
                "边界被侵犯时的反应，常掩盖着受伤或无力",
                "常伴肌肉紧绷、语速变快、事后自责",
                "离开现场 2 分钟，先描述发生了什么再描述感受", "生气", "暴躁", "火大", "fn", "sq"));
        add(item(k, "emo_shame", "羞耻",
                "觉得「我这个人有问题」，而非「我这件事没做好」",
                "常伴想消失、回避目光、反复回想尴尬场面",
                "把「我很糟」改写成「我做了一件让我不舒服的事」", "丢脸", "自责", "内疚", "xc", "zz"));
        add(item(k, "emo_lonely", "孤独",
                "渴望被理解但没有对象，或有人在身边仍觉得没人懂",
                "常伴深夜加重、刷手机停不下来、觉得打扰别人",
                "给一个久未联系的人发一句具体的话，不谈情绪", "孤单", "没人懂", "gd", "gl"));
        add(item(k, "emo_numb", "麻木",
                "情绪反应变钝，好事坏事都没什么感觉",
                "常出现在长期高压或长期压抑之后，是一种保护",
                "做一次身体扫描：从脚趾到头顶，只注意感觉", "空白", "没感觉", "mm", "mg"));
        add(item(k, "emo_overwhelm", "压迫感",
                "事情多到无法排序，大脑停转",
                "常伴「什么都做不完」的念头与拖延",
                "只写下一件事，且限定 5 分钟内能开始", "压力大", "喘不过气", "ypg", "yl"));
        add(item(k, "emo_fear", "恐惧",
                "对具体对象的强烈回避冲动",
                "常伴回避行为，回避短期有效但长期加重",
                "把恐惧对象拆成 5 级，只做第 1 级（渐进暴露）", "害怕", "恐惧", "kj", "hp"));
    }

    // ---------------- 第二块：认知扭曲索引（复用 FR-21 内容源） ----------------

    private void loadDistortions() {
        String k = "DISTORTION";
        add(item(k, "dist_allornothing", "非黑即白",
                "把结果分成完全成功或彻底失败，没有中间地带",
                "出现「要么…要么…」「完蛋了」「一点用都没有」",
                "把这句话改成带百分比的版本，例如「做到了 60%」", "全或无", "极端化", "fhjb", "qh"));
        add(item(k, "dist_overgeneral", "以偏概全",
                "把一次失败当成永远的规律",
                "出现「总是」「从来」「每次都」",
                "找出一个反例：有哪一次不是这样？", "过度概括", "一概而论", "ybpq"));
        add(item(k, "dist_filter", "心理过滤",
                "只挑负面细节，忽略同时存在的正面信息",
                "别人夸了三点，只记住那句轻微的批评",
                "把今天发生的三件事写下来，不分好坏", "选择性注意", "xlgl"));
        add(item(k, "dist_discount", "否定正面",
                "把好的结果解释成运气、偶然、别人也会",
                "出现「这不算」「只是碰巧」",
                "写下「如果是我朋友做到这件事，我会怎么说」", "贬低正面", "fdzm"));
        add(item(k, "dist_jump", "妄下结论",
                "没有证据就推断别人怎么想、事情会怎样",
                "出现「他肯定觉得我…」「肯定会失败」",
                "区分「事实」与「我的推测」，两列对照写", "读心术", "预言灾难", "wxjl"));
        add(item(k, "dist_magnify", "放大与缩小",
                "把自己的失误放大，把自己的优点缩小",
                "同一件事对自己的标准明显严于对别人",
                "用对朋友说话的语气，把这件事对自己说一遍", "灾难化", "fdysx"));
        add(item(k, "dist_should", "应该式",
                "用「必须」「应该」要求自己或他人，做不到就自责或愤怒",
                "出现「我应该更努力」「他不应该这样」",
                "把「应该」换成「我希望」，看感受有何不同", "必须式", "ygshi"));
        add(item(k, "dist_label", "贴标签",
                "把一次行为定义成整个人",
                "出现「我就是个废物」「他是个自私的人」",
                "把标签换回具体行为：「我这次没做到」", "标签化", "tbq"));
        add(item(k, "dist_blame", "归罪于己",
                "把不由自己控制的事算成自己的责任",
                "出现「都是因为我」",
                "画三个圈：我控制的、我影响的、我控制不了的", "个人化", "gzyj"));
        add(item(k, "dist_emotional", "情绪化推理",
                "因为感觉强烈就认定事实如此",
                "出现「我感觉很糟，所以事情一定很糟」",
                "问一句：感觉是真的，但结论一定成立吗？", "情绪推理", "qxhtl"));
    }

    // ---------------- 第三块：练习索引（按「最想解决什么」反查） ----------------

    private void loadPractices() {
        String k = "PRACTICE";
        add(item(k, "prac_breath478", "4-7-8 呼吸",
                "吸气 4 秒、屏息 7 秒、呼气 8 秒，做 3~4 轮",
                "适合：急性焦虑、入睡困难、心跳快",
                "现在就做 3 轮，约 1 分钟", "呼吸", "放松", "hx"));
        add(item(k, "prac_box", "箱式呼吸",
                "吸 4、屏 4、呼 4、屏 4，四段等长",
                "适合：需要保持清醒但情绪激动时", "开会前、发言前做 2 轮", "呼吸", "箱式", "xs"));
        add(item(k, "prac_thought7", "七栏思维记录",
                "情境→情绪→自动思维→证据支持→证据反对→替代思维→结果",
                "适合：反复想同一件事、情绪强烈且说不清原因", "只填前三栏，5 分钟内能完成", "思维记录", "七栏", "qlswjl"));
        add(item(k, "prac_behavior", "行为激活",
                "不等心情好了再行动，而是先安排小行动，心情跟着动",
                "适合：低落、拖延、提不起劲", "列 3 件 5 分钟内能做完的小事，选一件现在做", "行动", "激活", "xwjh"));
        add(item(k, "prac_scenario", "渐进式情景练习",
                "把害怕的场景拆成 5 级，从最轻的一级开始",
                "适合：明确回避行为、社交紧张", "只写 5 级清单，今天不执行", "暴露", "情景", "jjqj"));
        add(item(k, "prac_body", "身体扫描",
                "从脚趾到头顶逐段注意身体感觉，不做评判",
                "适合：麻木、解离、躺在床上脑子停不下来", "只做双脚到膝盖，约 3 分钟", "扫描", "正念", "stsm"));
    }
}
