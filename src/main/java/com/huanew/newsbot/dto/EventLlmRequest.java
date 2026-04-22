package com.huanew.newsbot.dto;

import java.util.List;

/**
 * 发给本地模型的事件分析请求。
 *
 * @param eventTitle 事件标题
 * @param sources    参与该事件的来源列表
 * @param titles     参与该事件的新闻标题列表
 * @param snippets   参与该事件的正文片段列表
 */
public record EventLlmRequest(
        String eventTitle,
        List<String> sources,
        List<String> titles,
        List<String> snippets
) {
}
