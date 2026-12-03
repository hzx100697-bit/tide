package com.tide.gateway.ai;

import lombok.Data;

/** AI 响应对象。token 用量用于成本核算与配额校准。 */
@Data
public class AiResponse {

    private String content;
    private int inputTokens;
    private int outputTokens;
    private String model;
    private long elapsedMs;

    public static AiResponse of(String content, int in, int out, String model, long elapsed) {
        AiResponse r = new AiResponse();
        r.content = content;
        r.inputTokens = in;
        r.outputTokens = out;
        r.model = model;
        r.elapsedMs = elapsed;
        return r;
    }
}
