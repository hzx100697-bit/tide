package com.tide.gateway.ai.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.gateway.ai.AiChatService;
import com.tide.gateway.ai.AiRequest;
import com.tide.gateway.ai.AiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 云端实现（7.3 节）。
 *
 * <p>{@code matchIfMissing = true} 保证配置项漏写时仍能启动并走云端——
 * 缺省配置必须指向能跑通的那条路，而不是启动报「找不到 Bean」。
 *
 * <p>本类只做两件事：把 AiRequest 转成厂商报文、把厂商响应解析成 AiResponse。
 * 其余一切（超时、重试、熔断、审计、脱敏）都不在这里。
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "llm.provider", havingValue = "cloud", matchIfMissing = true)
public class CloudApiAiServiceImpl implements AiChatService {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public CloudApiAiServiceImpl(
            @Value("${llm.cloud.base-url}") String baseUrl,
            @Value("${llm.cloud.api-key:}") String apiKey,
            @Value("${llm.cloud.model}") String model) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    @SuppressWarnings("unchecked")
    public AiResponse chat(AiRequest request) {
        if (apiKey == null || apiKey.isBlank()) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 服务未配置密钥");
        }
        long start = System.currentTimeMillis();

        Map<String, Object> body = Map.of(
                "model", model,
                "max_tokens", request.getMaxTokens() == null ? 800 : request.getMaxTokens(),
                "system", request.getSystemPrompt() == null ? "" : request.getSystemPrompt(),
                "messages", toVendorMessages(request)
        );

        Map<String, Object> resp = restClient.post()
                .uri("/v1/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .header("anthropic-version", "2023-06-01")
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
    public List<float[]> embed(List<String> texts) {
        // 云端向量化接口与对话接口不同，本项目知识库数据量小，默认走本地向量化
        throw BizException.of(ErrorCode.AI_UNAVAILABLE, "当前 provider 未提供向量化能力");
    }

    @Override
    public Availability checkAvailability() {
        if (apiKey == null || apiKey.isBlank()) {
            return Availability.down("未配置 API Key");
        }
        return Availability.up();
    }

    private List<Map<String, String>> toVendorMessages(AiRequest request) {
        List<Map<String, String>> list = new ArrayList<>();
        for (AiRequest.Message m : request.getMessages()) {
            list.add(Map.of("role", m.getRole(), "content", m.getContent()));
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private AiResponse parse(Map<String, Object> resp, long elapsed) {
        String content = "";
        Object contentObj = resp.get("content");
        if (contentObj instanceof List<?> blocks && !blocks.isEmpty()) {
            Object first = blocks.get(0);
            if (first instanceof Map<?, ?> m && m.get("text") != null) {
                content = String.valueOf(m.get("text"));
            }
        }
        int in = 0;
        int out = 0;
        Object usage = resp.get("usage");
        if (usage instanceof Map<?, ?> u) {
            in = u.get("input_tokens") instanceof Number n ? n.intValue() : 0;
            out = u.get("output_tokens") instanceof Number n ? n.intValue() : 0;
        }
        String usedModel = resp.get("model") == null ? model : String.valueOf(resp.get("model"));
        return AiResponse.of(content, in, out, usedModel, elapsed);
    }
}
