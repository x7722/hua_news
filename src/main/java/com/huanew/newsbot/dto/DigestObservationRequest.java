package com.huanew.newsbot.dto;

import java.util.List;

/**
 * 发给模型的整轮新闻观察请求。
 *
 * @param eventTitles     事件标题列表
 * @param categories      分类列表
 * @param summaries       摘要列表
 * @param impacts         看点列表
 * @param tags            标签列表
 * @param importantEvents 重点事件标题列表
 */
public record DigestObservationRequest(
        List<String> eventTitles,
        List<String> categories,
        List<String> summaries,
        List<String> impacts,
        List<String> tags,
        List<String> importantEvents
) {
}
