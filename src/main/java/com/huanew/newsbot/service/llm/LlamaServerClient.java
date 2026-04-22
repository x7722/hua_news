package com.huanew.newsbot.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huanew.newsbot.config.LlamaProperties;
import com.huanew.newsbot.dto.DigestObservationRequest;
import com.huanew.newsbot.dto.DigestObservationResponse;
import com.huanew.newsbot.dto.EventLlmRequest;
import com.huanew.newsbot.dto.EventLlmResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
/**
 * 基于 llama-server 的本地模型客户端实现。
 * 当前按 OpenAI 兼容接口风格发起请求，并强制模型仅返回 JSON。
 */
public class LlamaServerClient implements LlmClient {

    private final LlamaProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public LlamaServerClient(LlamaProperties properties, ObjectMapper objectMapper, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(properties.getTimeoutSeconds()));
        requestFactory.setReadTimeout(Duration.ofSeconds(properties.getTimeoutSeconds()));
        this.restClient = restClientBuilder
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public EventLlmResponse analyzeEvent(EventLlmRequest request) {
        try {
            return parseEventContent(postChat(buildEventSystemPrompt(), buildEventUserPrompt(request)));
        } catch (Exception ex) {
            log.error("调用本地 llama-server 分析事件失败。", ex);
            throw new IllegalStateException("本地模型分析事件失败。", ex);
        }
    }

    @Override
    public DigestObservationResponse summarizeDigest(DigestObservationRequest request) {
        try {
            return parseDigestContent(postChat(buildDigestSystemPrompt(), buildDigestUserPrompt(request)));
        } catch (Exception ex) {
            log.error("调用本地 llama-server 生成整轮新闻观察失败。", ex);
            throw new IllegalStateException("本地模型生成整轮新闻观察失败。", ex);
        }
    }

    /**
     * 统一的聊天调用入口。
     * 当前实现保持“每次请求都是一轮全新的 system + user”，不复用历史消息，
     * 所以不会出现任务跑久了上下文越来越长的问题。
     */
    private String postChat(String systemPrompt, String userPrompt) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("model", properties.getModel());
        payload.put("temperature", properties.getTemperature());
        payload.put("max_tokens", properties.getMaxTokens());
        payload.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));

        JsonNode response = restClient.post()
                .uri(properties.getChatPath())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(JsonNode.class);
        return response.path("choices").path(0).path("message").path("content").asText("");
    }

    /**
     * 兼容现有测试入口，解析事件分析结果。
     */
    EventLlmResponse parseContent(String content) throws Exception {
        return parseEventContent(content);
    }

    /**
     * 解析单个事件分析结果。
     * 这里单独拆出来，是为了把“事件分析 JSON”和“整轮观察 JSON”清晰分开，
     * 避免后面扩展字段时互相影响。
     */
    EventLlmResponse parseEventContent(String content) throws Exception {
        String json = extractJsonObject(content);
        JsonNode node = objectMapper.readTree(json);
        return new EventLlmResponse(
                node.path("summary").asText(""),
                node.path("impact").asText(""),
                readStringArray(node, "keywords"),
                node.path("category").asText(""),
                node.path("importance").isNumber() ? node.get("importance").asInt() : 1
        );
    }

    /**
     * 解析整轮新闻观察结果。
     * 这部分字段面向总览后的“编辑部观察”，和单条事件摘要不是一个维度。
     */
    DigestObservationResponse parseDigestContent(String content) throws Exception {
        String json = extractJsonObject(content);
        JsonNode node = objectMapper.readTree(json);
        return new DigestObservationResponse(
                readStringArray(node, "trends"),
                readStringArray(node, "followUps"),
                readStringArray(node, "cautions"),
                readStringArray(node, "nextFocus")
        );
    }

    /**
     * 读取字符串数组字段，并自动过滤空字符串。
     * 这样即便模型返回了空数组元素，也不会污染最终模板。
     */
    private List<String> readStringArray(JsonNode node, String fieldName) {
        List<String> values = new ArrayList<>();
        if (node.has(fieldName) && node.get(fieldName).isArray()) {
            for (JsonNode item : node.get(fieldName)) {
                String value = item.asText("");
                if (!value.isBlank()) {
                    values.add(value);
                }
            }
        }
        return values;
    }

    /**
     * 事件分析提示词，面向单个聚类事件。
     * 这里显式要求输出 impact，便于后续在详细新闻模板里展示“看点/影响”。
     */
    private String buildEventSystemPrompt() {
        return """
                你是本地新闻事件整理助手。
                你只能输出一个 JSON 对象。
                不允许输出 markdown。
                不允许输出解释说明。
                如果信息不足，summary 返回空字符串，impact 返回空字符串，keywords 返回空数组，category 返回空字符串，importance 返回 1。
                输出格式必须为:
                {"summary":"...","impact":"...","keywords":["..."],"category":"...","importance":1}
                """;
    }

    /**
     * 整轮观察提示词，面向一批新闻的编辑部总结。
     * 这里把输出固定成 4 个数组，目的是让下游模板稳定，不被模型自由发挥打乱结构。
     */
    private String buildDigestSystemPrompt() {
        return """
                你是新闻编辑部值班分析助手。
                你只能输出一个 JSON 对象。
                不允许输出 markdown。
                不允许输出解释说明。
                输出格式必须为:
                {"trends":["..."],"followUps":["..."],"cautions":["..."],"nextFocus":["..."]}
                每个数组控制在 2 到 3 条，句子简洁，适合手机阅读。
                """;
    }

    /**
     * 单事件用户提示词。
     * 这里只喂有限数量的来源、标题和正文片段，避免 prompt 被整篇正文撑爆。
     */
    private String buildEventUserPrompt(EventLlmRequest request) {
        return """
                请基于以下新闻事件，输出摘要、看点/影响、关键词、分类、重要性评分。
                summary 控制在 2 到 4 句，impact 控制在 1 到 2 句。
                对存在争议或信息不完整的部分标注“待核实”。
                仅输出 JSON。

                事件标题: %s
                来源: %s
                标题列表:
                - %s

                内容摘要:
                - %s
                """.formatted(
                request.eventTitle(),
                String.join(" / ", request.sources()),
                String.join("\n- ", request.titles()),
                String.join("\n- ", request.snippets())
        );
    }

    /**
     * 整轮观察用户提示词。
     * 这里输入的是“多条事件的压缩信息”，让模型站在编辑部视角总结趋势，
     * 而不是对某一条新闻再重复写摘要。
     */
    private String buildDigestUserPrompt(DigestObservationRequest request) {
        return """
                请基于以下一轮新闻，生成本轮新闻观察。
                trends 表示主要趋势，followUps 表示值得继续跟踪，cautions 表示需要谨慎看待或信息量偏低的点，
                nextFocus 表示下一轮建议关注方向。仅输出 JSON。

                事件标题:
                - %s

                分类:
                - %s

                摘要:
                - %s

                看点:
                - %s

                标签:
                - %s

                重点事件:
                - %s
                """.formatted(
                String.join("\n- ", request.eventTitles()),
                String.join("\n- ", request.categories()),
                String.join("\n- ", request.summaries()),
                String.join("\n- ", request.impacts()),
                String.join("\n- ", request.tags()),
                String.join("\n- ", request.importantEvents())
        );
    }

    /**
     * 从模型原始输出里截取 JSON 对象。
     *
     * @param raw 模型原始输出
     * @return 提取后的 JSON 字符串
     */
    private String extractJsonObject(String raw) {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return raw.substring(start, end + 1);
        }
        return raw;
    }
}
