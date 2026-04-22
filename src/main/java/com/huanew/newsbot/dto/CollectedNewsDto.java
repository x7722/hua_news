package com.huanew.newsbot.dto;

import java.time.LocalDateTime;

/**
 * 原始采集结果对象。
 *
 * @param source      新闻来源名称
 * @param title       原始标题
 * @param url         原始链接
 * @param content     原始正文或摘要
 * @param publishedAt 原始发布时间
 * @param category    原始分类
 */
public record CollectedNewsDto(
        String source,
        String title,
        String url,
        String content,
        LocalDateTime publishedAt,
        String category
) {
}
