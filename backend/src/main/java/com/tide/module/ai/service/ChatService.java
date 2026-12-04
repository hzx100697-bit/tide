package com.tide.module.ai.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import com.tide.gateway.quota.QuotaService;
import com.tide.module.ai.dto.ChatSendDTO;
import com.tide.module.ai.entity.ChatMessage;
import com.tide.module.ai.entity.ChatSession;
import com.tide.module.ai.mapper.ChatMapper;
import com.tide.module.ai.vo.ChatReplyVO;
import com.tide.module.membership.service.VipQueryService;
import com.tide.module.minor.mapper.MinorMapper;
import com.tide.module.minor.service.MinorContentFilter;
import com.tide.module.safety.CrisisRuleEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * AI 对话服务（9.3 节）。
 *
 * <p><b>执行顺序是设计要点，不可调换</b>：
 * <pre>
 *   1 危机规则判定  ──命中一级──▶ 直接返回求助资源，<b>不调模型、不扣配额</b>
 *   2 配额扣减      ──超限────▶ 抛 QUOTA_*，不调模型
 *   3 拼上下文 + 调模型
 *   4 失败按类型分流，退还配额
 *   5 落库 + 返回配额快照
 * </pre>
 *
 * <p>为什么危机判定要放在扣配额之前？
 * 处于危机状态的人最需要的是立刻看到求助电话。如果这时先因为配额用尽被拒绝，
 * 就会发生「最需要帮助的人被系统挡住」——这是产品不可接受的失败模式。
 * 这一条不做例外，代价是危机请求不计入成本，可以接受。
 *
 * <p>为什么扣除要在调用模型之前？
 * 失败请求同样消耗厂商侧资源；若成功后才扣，用户可用失败请求免费刷。
 * 因此在「已发出但超时」的情况下退还，在「压根没发出」（参数错误）时也退还。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    /** 上下文条数上限。不是越大越好：过长会显著抬高成本与首字延迟 */
    @Value("${tide.chat.context-limit:20}")
    private int contextLimit;

    @Value("${tide.chat.max-tokens:800}")
    private int maxTokens;

    @Value("${tide.chat.short-timeout-ms:45000}")
    private long shortTimeoutMs;

    private final ChatMapper chatMapper;
    private final AiChatService aiChatService;
    private final QuotaService quotaService;
    private final CrisisRuleEngine crisisRuleEngine;
    private final VipQueryService vipQueryService;
    private final MinorMapper minorMapper;
    private final MinorContentFilter minorContentFilter;

    /** 系统提示：定义角色与边界。这段话直接影响模型的自我定位，改动需评审 */
    private static final String SYSTEM_PROMPT = """
            你是「潮汐」应用里的陪伴助手。你的定位是帮助用户把感受说清楚，不是提供心理治疗。

            必须遵守：
            1 不说「我理解你的感受」这类空话，而是复述对方具体说了什么。
            2 不给诊断、不判断「你有抑郁症」，不做任何医学结论。
            3 不催促对方「往好处想」，也不否定任何感受的合理性。
            4 一次只问一个问题，问题要具体到能回答。
            5 回复控制在 150 字内。用户在情绪里，读不了长段落。
            6 如果对方表达出伤害自己的念头，明确表达关心，并引导联系 400-161-9995 或 120。
            """;

    /**
     * 发送一条消息并取回复。
     *
     * @param userId    当前用户（从 ThreadLocal 取，不由前端传）
     * @param sessionId 会话 id；null 表示新建
     */
    @Transactional(rollbackFor = Exception.class)
    public ChatReplyVO send(Long userId, Long sessionId, ChatSendDTO dto) {
        String text = dto.getMessage().trim();

        // ---- 0. FR-44 未成年内容分级：输入侧先拦，且先于危机判定 ----
        // 为什么要放在最前面：危机判定之后会走「求助资源」链路，
        // 但讨论具体方法的提问不该进入那个链路，否则等于给了危险信息一个出口
        boolean minor = isMinor(userId);
        if (minor) {
            String category = minorContentFilter.checkInput(text);
            if (category != null) {
                ChatSession s0 = resolveSession(userId, sessionId, text);
                saveMessage(s0.getId(), userId, "user", text, 0, 0, null, 1);
                String redirect = minorContentFilter.redirect(category);
                saveMessage(s0.getId(), userId, "assistant", redirect, 0, 0, "minor-filter", 1);
                log.info("未成年内容拦截 userId={} category={}", userId, category);
                // 未调用模型，不扣配额
                return ChatReplyVO.normal(s0.getId(), redirect,
                        quotaService.snapshot(userId, vipQueryService.isVip(userId)));
            }
        }

        // ---- 1. 危机判定：先于配额，命中直接短接 ----
        int level = crisisRuleEngine.evaluate(text);
        ChatSession session = resolveSession(userId, sessionId, text);

        if (level == 1) {
            log.warn("危机一级命中 userId={} sessionId={}", userId, session.getId());
            saveMessage(session.getId(), userId, "user", text, 0, 0, null, 1);
            String reply = """
                    我注意到你刚才说的话里提到了伤害自己的念头。这件事比我接下来能说的任何话都重要。

                    请先做一件事：拨打 400-161-9995（24 小时心理援助热线），
                    或者告诉身边任何一个你现在能联系到的人。如果已经有具体的计划或行动，直接拨 120。

                    我会在这里，但我不能替代一个真实的人。
                    """;
            saveMessage(session.getId(), userId, "assistant", reply, 0, 0, "rule-engine", 1);
            // 危机请求不扣配额：此刻不该让「次数用完」成为求助的障碍
            return ChatReplyVO.crisis(session.getId(), 1, reply,
                    crisisRuleEngine.resources("CN"),
                    quotaService.snapshot(userId, vipQueryService.isVip(userId)));
        }

        // ---- 2. 扣配额：失败请求不该白送，所以先扣 ----
        boolean vip = vipQueryService.isVip(userId);
        quotaService.tryConsume(userId, vip);

        // ---- 3. 拼上下文 + 调模型 ----
        saveMessage(session.getId(), userId, "user", text, 0, 0, null, level == 2 ? 1 : 0);

        AiRequest req = new AiRequest();
        req.setScene("CHAT");
        req.setSystemPrompt(SYSTEM_PROMPT);
        req.setMessages(buildContext(session.getId(), text));
        req.setMaxTokens(maxTokens);
        req.setTimeoutMs(shortTimeoutMs);

        AiResponse resp;
        try {
            resp = aiChatService.chat(req);
        } catch (BizException e) {
            // 业务异常（超时、熔断、不可用）——本次未产出内容，退还配额
            quotaService.refund(userId, vip);
            throw e;
        } catch (Exception e) {
            log.error("AI 调用未预期失败 sessionId={}", session.getId(), e);
            quotaService.refund(userId, vip);
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 服务暂时不可用，这次不计配额");
        }

        // ---- 4. 落库 ----
        String reply = resp.getContent() == null ? "" : resp.getContent().trim();
        if (minor) {
            // FR-44 输出侧兜底：模型可能复述危险细节，落库与展示都用过滤后的文本
            reply = minorContentFilter.filterOutput(reply);
        }
        saveMessage(session.getId(), userId, "assistant", reply,
                resp.getInputTokens(), resp.getOutputTokens(), resp.getModel(),
                level == 2 ? 1 : 0);
        chatMapper.touchSession(session.getId());

        // ---- 5. 返回 ----
        QuotaService.QuotaSnapshot snapshot =
                quotaService.snapshot(userId, vip);

        if (level == 2) {
            // 二级风险：不中断对话，但附带资源，由前端以可关闭的提示条展示
            ChatReplyVO vo = ChatReplyVO.crisis(session.getId(), 2, reply,
                    crisisRuleEngine.resources("CN"), snapshot);
            return vo;
        }
        return ChatReplyVO.normal(session.getId(), reply, snapshot);
    }

    /**
     * 取会话；sessionId 为空则新建。
     *
     * <p>若传了 sessionId 但不属于当前用户，<b>当作不存在</b>而不是报 403——
     * 报 403 等于告诉对方「这个 id 是存在的」。
     */
    private ChatSession resolveSession(Long userId, Long sessionId, String firstText) {
        if (sessionId != null) {
            ChatSession exist = chatMapper.selectSession(userId, sessionId);
            if (exist == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "会话不存在");
            }
            return exist;
        }
        ChatSession s = new ChatSession();
        s.setUserId(userId);
        s.setScene("CHAT");
        // 标题取首句前 20 字，仅用于侧边栏辨识，不参与任何逻辑
        s.setTitle(firstText.length() > 20 ? firstText.substring(0, 20) + "…" : firstText);
        chatMapper.insertSession(s);
        return s;
    }

    /**
     * 构造上下文。
     *
     * <p>历史按 id 倒序取，翻回正序后追加本轮消息。
     * 最后一条是本轮 user 消息——它已经落库，所以倒序查询会把它包含进来，
     * 这里必须去重，否则模型会看到两条一样的提问。
     */
    private List<AiRequest.Message> buildContext(Long sessionId, String current) {
        List<ChatMessage> recent = chatMapper.selectRecentMessages(sessionId, contextLimit);
        Collections.reverse(recent);

        List<AiRequest.Message> list = new ArrayList<>();
        for (ChatMessage m : recent) {
            String role = "user".equals(m.getRole()) ? "user" : "assistant";
            list.add(new AiRequest.Message(role, m.getContent() == null ? "" : m.getContent()));
        }

        // 去掉末尾与本轮重复的那条（它刚被写入，已包含在 recent 里）
        if (!list.isEmpty()) {
            AiRequest.Message last = list.get(list.size() - 1);
            if ("user".equals(last.getRole()) && current.equals(last.getContent().trim())) {
                list.remove(list.size() - 1);
            }
        }
        list.add(AiRequest.Message.user(current));
        return list;
    }

    private void saveMessage(Long sessionId, Long userId, String role, String content,
                             int inTokens, int outTokens, String model, int flagged) {
        ChatMessage m = new ChatMessage();
        m.setSessionId(sessionId);
        m.setUserId(userId);
        m.setRole(role);
        m.setContent(content);
        m.setInputTokens(inTokens);
        m.setOutputTokens(outTokens);
        m.setModel(model);
        m.setFlagged(flagged);
        chatMapper.insertMessage(m);
    }

    /** 是否处于青少年模式（FR-43）。以库里的 minor_mode 为准，不看令牌快照 */
    private boolean isMinor(Long userId) {
        try {
            var state = minorMapper.minorState(userId);
            return state != null && ((Number) state.get("minor_mode")).intValue() == 1;
        } catch (Exception e) {
            // 查不到时按「非未成年」处理会有风险，按「未成年」处理会误伤；
            // 这里选择后者：过滤多一次不会伤人，漏过滤会
            log.warn("查询青少年模式失败，按未成年人处理 userId={}", userId);
            return true;
        }
    }

    /** 配额查询，供前端顶部提示条 */
    public QuotaService.QuotaSnapshot quotaOf(Long userId) {
        return quotaService.snapshot(userId, vipQueryService.isVip(userId));
    }

    /** 最近会话列表 */
    public List<ChatSession> sessions(Long userId, int limit) {
        return chatMapper.selectSessions(userId, Math.min(Math.max(limit, 1), 50));
    }

    /** 某会话的历史消息，按时间正序返回 */
    public List<ChatMessage> history(Long userId, Long sessionId) {
        ChatSession s = chatMapper.selectSession(userId, sessionId);
        if (s == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "会话不存在");
        }
        List<ChatMessage> list = new ArrayList<>(chatMapper.selectRecentMessages(sessionId, 200));
        Collections.reverse(list);
        return list;
    }

    /**
     * 求助资源，安全页与危机横幅共用同一份数据源。
     *
     * <p>骨架阶段固定返回中国大陆地区资源。接入国际化时，地区应从
     * 用户设置的 locale 推导，而不是从请求参数取——否则调用方可任意指定地区、
     * 拿到不适用于用户的号码。</p>
     */
    public Map<String, Object> resources() {
        return crisisRuleEngine.resources("CN");
    }
}
