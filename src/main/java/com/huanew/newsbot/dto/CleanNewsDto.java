package com.huanew.newsbot.dto;

import java.time.LocalDateTime;

/**
 * 清洗后的新闻对象。
 * 这个对象会进入去重、聚类等规则处理阶段，因此补充了标题哈希和 URL 哈希等标准化字段。
 *
 * @param source              新闻来源名称
 * @param title               清洗后保留的标题展示值
 * @param normalizedTitle     规范化标题
 * @param normalizedTitleHash 规范化标题哈希
 * @param url                 原始或修正后的链接
 * @param normalizedUrlHash   规范化 URL 哈希
 * @param content             纯文本正文
 * @param publishedAt         归一化后的发布时间
 * @param category            安全兜底后的分类
 */
public record CleanNewsDto(
        String source,
        String title,
        String normalizedTitle,
        String normalizedTitleHash,
        String url,
        String normalizedUrlHash,
        String content,
        LocalDateTime publishedAt,
        String category
) {
}
