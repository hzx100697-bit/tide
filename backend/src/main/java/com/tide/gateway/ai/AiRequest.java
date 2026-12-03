package com.tide.gateway.ai;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** AI 请求对象（7.2 节）。用对象封装而非多参数，便于扩展时不改签名。 */
@Data
public class AiRequest {

    /** 场景码：CHAT / DISTORTION / SUGGEST / WEEKLY */
    private String scene;

    /** 系统提示，定义角色与边界 */
    private String systemPrompt;

    /** 消息列表 */
    private List<Message> messages = new ArrayList<>();

    /** 是否需要结构化输出（扭曲识别需要） */
    private String jsonSchema;

    /** 输出上限，控成本与内容风险 */
    private Integer maxTokens;

    /** 单次超时，短任务可下调以更快降级 */
    private Long timeoutMs;

    @Data
    public static class Message {
        /** user / assistant */
        private String role;
        private String content;

        public Message() {
        }

        public Message(String role, String content) {
            this.role = role;
            this.content = content;
        }

        public static Message user(String c) {
            return new Message("user", c);
        }

        public static Message assistant(String c) {
            return new Message("assistant", c);
        }
    }
}
