package com.tide.gateway.ai.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 本地自部署实现（7.3 节）。
 *
 * <p>适用场景：答辩环境无外网、心理数据不宜出境、需要固定成本。
 * 触发条件 {@code llm.provider=local}，与云端实现互斥。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "llm.provider", havingValue = "local")
public class LocalServiceAiServiceImpl implements AiChatService {

    private final RestClient restClient;
    private final String model;

    public LocalServiceAiServiceImpl(
            @Value("${llm.local.base-url}") String baseUrl,
            @Value("${llm.local.model}") String model) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.model = model;
    }

    @Override
    @SuppressWarnings("unchecked")
    public AiResponse chat(AiRequest request) {
        long start = System.currentTimeMillis();

        List<Map<String, String>> msgs = new ArrayList<>();
        if (request.getSystemPrompt() != null && !request.getSystemPrompt().isBlank()) {
            msgs.add(Map.of("role", "system", "content", request.getSystemPrompt()));
        }
        for (AiRequest.Message m : request.getMessages()) {
            msgs.add(Map.of("role", m.getRole(), "content", m.getContent()));
        }

        Map<String, Object> body = Map.of(
                "model", model,
                "messages", msgs,
                "stream", false,
                "options", Map.of("num_predict", request.getMaxTokens() == null ? 800 : request.getMaxTokens())
        );

        Map<String, Object> resp = restClient.post()
                .uri("/api/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);

        if (resp == null) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE);
        }
        return parse(resp, System.currentTimeMillis() - start);
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<float[]> embed(List<String> texts) {
        List<float[]> result = new ArrayList<>();
        for (String t : texts) {
            Map<String, Object> resp = restClient.post()
                    .uri("/api/embeddings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model, "prompt", t))
                    .retrieve()
                    .body(Map.class);
            if (resp == null || !(resp.get("embedding") instanceof List<?> emb)) {
                throw BizException.of(ErrorCode.AI_UNAVAILABLE, "向量化失败");
            }
            float[] v = new float[emb.size()];
            for (int i = 0; i < emb.size(); i++) {
                v[i] = ((Number) emb.get(i)).floatValue();
            }
            result.add(v);
        }
        return result;
    }

    @Override
    public Availability checkAvailability() {
        try {
            restClient.get().uri("/api/tags").retrieve().toBodilessEntity();
            return Availability.up();
        } catch (Exception e) {
            return Availability.down("本地推理服务不可达");
        }
    }

    @SuppressWarnings("unchecked")
    private AiResponse parse(Map<String, Object> resp, long elapsed) {
        String content = "";
        Object msg = resp.get("message");
        if (msg instanceof Map<?, ?> m && m.get("content") != null) {
            content = String.valueOf(m.get("content"));
        }
        int in = 0;
        int out = 0;
        if (resp.get("prompt_eval_count") instanceof Number n) {
            in = n.intValue();
        }
        if (resp.get("eval_count") instanceof Number n) {
            out = n.intValue();
        }
        return AiResponse.of(content, in, out, model, elapsed);
    }
}
