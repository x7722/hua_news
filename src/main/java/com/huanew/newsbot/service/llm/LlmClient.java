package com.huanew.newsbot.service.llm;

import com.huanew.newsbot.dto.EventLlmRequest;
import com.huanew.newsbot.dto.EventLlmResponse;
import com.huanew.newsbot.dto.DigestObservationRequest;
import com.huanew.newsbot.dto.DigestObservationResponse;

/**
 * 本地大模型客户端统一接口。
 * 当前默认实现为 llama-server，后续如果切换 Ollama，只要补一个实现类即可。
 */
public interface LlmClient {

    /**
     * 对一个聚类事件做摘要、标签、分类和重要性分析。
     *
     * @param request 模型请求体
     * @return 结构化分析结果
     */
    EventLlmResponse analyzeEvent(EventLlmRequest request);

    /**
     * 对一轮新闻生成整体观察。
     *
     * @param request 模型请求体
     * @return 结构化观察结果
     */
    DigestObservationResponse summarizeDigest(DigestObservationRequest request);
}
