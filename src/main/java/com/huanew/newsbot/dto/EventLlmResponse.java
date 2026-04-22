package com.huanew.newsbot.dto;

import java.util.List;

/**
 * 本地模型返回的结构化分析结果。
 *
 * @param summary    事件一句话摘要
 * @param impact     事件看点或潜在影响
 * @param keywords   关键词列表
 * @param category   模型判断的分类
 * @param importance 重要性评分，范围约定为 1 到 5
 */
public record EventLlmResponse(
        String summary,
        String impact,
        List<String> keywords,
        String category,
        Integer importance
) {
    /** 返回一个空结果对象，供兜底逻辑使用。 */
    public static EventLlmResponse empty() {
        return new EventLlmResponse("", "", List.of(), "", 1);
    }
}
