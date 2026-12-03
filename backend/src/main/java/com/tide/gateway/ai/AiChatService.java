package com.tide.gateway.ai;

import java.util.List;

/**
 * AI 网关接口（7.2 节）。
 *
 * <p>业务代码只依赖这个接口，不依赖任何厂商 SDK。
 * 一个 {@link #chat} 覆盖对话、扭曲识别、建议、周报四类业务——
 * 它们的本质都是「给上下文、要一段文本」，差异只在提示词与是否需要结构化输出。
 *
 * <p><b>换一家模型厂商时需要改的代码才允许放在实现类里</b>；
 * 超时、重试、熔断、配额、审计一律在装饰器与切面上，不写在实现中。
 */
public interface AiChatService {

    /** 文本生成 */
    AiResponse chat(AiRequest request);

    /** 向量化，供知识库检索使用 */
    List<float[]> embed(List<String> texts);

    /** 是否可用；不可用时给出原因，供降级判断 */
    Availability checkAvailability();

    record Availability(boolean available, String reason) {
        public static Availability up() {
            return new Availability(true, null);
        }

        public static Availability down(String reason) {
            return new Availability(false, reason);
        }
    }
}
